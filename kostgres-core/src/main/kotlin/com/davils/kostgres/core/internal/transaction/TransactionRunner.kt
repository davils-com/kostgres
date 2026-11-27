/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.davils.kostgres.core.internal.transaction

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.node.Node
import com.davils.kostgres.core.internal.node.Route
import com.davils.kostgres.core.internal.node.Router
import com.davils.kostgres.core.internal.pool.PoolBorrow
import com.davils.kostgres.core.internal.resilience.Attempt
import com.davils.kostgres.core.internal.resilience.Guard
import com.davils.kostgres.core.internal.resilience.RetryPolicy
import com.davils.kostgres.core.internal.session.SessionBegin
import com.davils.kostgres.core.internal.telemetry.Telemetry
import com.davils.kostgres.core.internal.tenancy.Tenancy
import com.davils.kostgres.core.internal.tenancy.TenantScope
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.transaction.Commit
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.core.transaction.TransactionOptions
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.sql.Connection
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class TransactionRunner(
    private val router: Router,
    private val tenancy: Tenancy,
    private val dispatcher: CoroutineDispatcher,
    private val escalation: CancelEscalation,
    private val classifier: FailureClassifier,
    private val guard: Guard,
    private val telemetry: Telemetry,
    private val applicationName: String,
    private val fetchSize: Int,
    private val timeSource: TimeSource,
) {
    suspend fun <T> run(
        options: TransactionOptions,
        block: suspend Transaction.() -> T,
    ): Outcome<Commit<T>, DatabaseFailure> {
        if (options.deadline?.isExpired == true) return Outcome.Failure(EXPIRED)
        return when (val scope = tenancy.scope()) {
            is TenantScope.Refused -> Outcome.Failure(scope.failure)
            is TenantScope.Open -> scoped(TransactionPlan(options, scope), block)
        }
    }

    private suspend fun <T> scoped(
        plan: TransactionPlan,
        block: suspend Transaction.() -> T,
    ): Outcome<Commit<T>, DatabaseFailure> {
        val ambient = currentCoroutineContext()[AmbientTransaction]
        if (ambient != null && ambient.owner === this) return joined(ambient.transaction, plan, block)
        val options = plan.options
        val mark = timeSource.markNow()
        val span = telemetry.transaction(options.operation, options.isReadOnly)
        var attempts = 0
        var failure: DatabaseFailure? = ABANDONED
        try {
            val outcome = guard.run(options.isRetried) {
                attempts++
                if (attempts > 1) telemetry.retried()
                attempted(plan, block)
            }
            failure = outcome.failureOrNull()
            return outcome
        } finally {
            telemetry.finished(
                operation = options.operation,
                isReadOnly = options.isReadOnly,
                failure = failure,
                duration = mark.elapsedNow(),
            )
            telemetry.ended(span, failure)
        }
    }

    private suspend fun <T> attempted(plan: TransactionPlan, block: suspend Transaction.() -> T): Attempt<Commit<T>> {
        val options = plan.options
        if (options.deadline?.isExpired == true) return Attempt.Failed(EXPIRED, isReplayable = false)
        val limit = options.deadline?.remaining
        val route = router.route(
            isReadOnly = options.isReadOnly,
            preference = options.preference,
            after = options.after,
            limit = limit,
        )
        return when (route) {
            is Route.Refused -> Attempt.Failed(route.failure, isReplayable = true)
            is Route.To -> borrowed(node = route.node, plan = plan, block = block, limit = limit)
        }
    }

    private suspend fun <T> borrowed(
        node: Node,
        plan: TransactionPlan,
        block: suspend Transaction.() -> T,
        limit: Duration?,
    ): Attempt<Commit<T>> {
        val mark = timeSource.markNow()
        val borrow = node.borrow(limit)
        telemetry.waited(node.name, mark.elapsedNow())
        return when (borrow) {
            is PoolBorrow.Refused -> Attempt.Failed(borrow.failure, isReplayable = true)
            is PoolBorrow.Borrowed -> owned(Lease(node, borrow.session), plan, block)
        }
    }

    private suspend fun <T> joined(
        transaction: RunningTransaction,
        plan: TransactionPlan,
        block: suspend Transaction.() -> T,
    ): Outcome<Commit<T>, DatabaseFailure> {
        val statement = transaction.statementTimeout
        val lock = transaction.lockTimeout
        val refusal = refusalOf(transaction, plan) ?: tightened(transaction, plan)
        if (refusal != null) return Outcome.Failure(refusal)
        try {
            val value = transaction.block()
            val failure = transaction.state.failure
            return failure?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(Commit(value, position = null))
        } finally {
            withContext(NonCancellable) { transaction.limited(statement = statement, lock = lock) }
        }
    }

    private suspend fun tightened(transaction: RunningTransaction, plan: TransactionPlan): DatabaseFailure? {
        val statement = minOf(a = transaction.statementTimeout, b = plan.options.statementTimeout)
        val lock = minOf(a = transaction.lockTimeout, b = plan.options.lockTimeout)
        val limited = transaction.limited(statement = statement, lock = lock)
        return (limited as? Outcome.Failure)?.failure
    }

    private fun refusalOf(transaction: RunningTransaction, plan: TransactionPlan): DatabaseFailure? {
        val options = plan.options
        val refusals = listOf(
            DatabaseFailure.ForeignTenant to (transaction.tenant != plan.scope.tenant),
            DatabaseFailure.Incompatible(IncompatibleReason.WriteInRead) to
                (!options.isReadOnly && transaction.isReadOnly),
            DatabaseFailure.Incompatible(IncompatibleReason.StricterIsolation) to
                (options.isolation > transaction.isolation),
        )
        val refused = refusals.firstOrNull { (_, isRefused) -> isRefused }
        return refused?.first ?: transaction.state.failure
    }

    private suspend fun <T> owned(
        lease: Lease,
        plan: TransactionPlan,
        block: suspend Transaction.() -> T,
    ): Attempt<Commit<T>> {
        val state = TransactionState()
        val calls = SessionCalls(
            session = lease.session,
            state = state,
            dispatcher = dispatcher,
            escalation = escalation,
            classifier = classifier,
        )
        try {
            val execution = Execution(state = state, calls = calls, plan = plan)
            return when (val outcome = execution.run(block)) {
                is Outcome.Success -> Attempt.Succeeded(outcome.value)
                is Outcome.Failure -> Attempt.Failed(outcome.failure, isReplayable = state.isReplayable)
            }
        } finally {
            withContext(NonCancellable) {
                calls.end()
                released(lease, state, plan.options.isReadOnly)
            }
        }
    }

    private suspend fun released(lease: Lease, state: TransactionState, isReadOnly: Boolean) {
        val failure = state.failure
        if (state.isPoisoned) telemetry.discarded(lease.node.name, failure)
        lease.node.pool.release(lease.session, isReusable = !state.isPoisoned)
        val isReplicaLost = failure is DatabaseFailure.Connection && !lease.node.isPrimary
        if (isReplicaLost) lease.node.suspect()
        val isDemoted = failure is DatabaseFailure.Server && failure.condition == Condition.ReadOnlyTransaction
        if (isDemoted && !isReadOnly) lease.node.pool.retire()
    }

    private inner class Execution(
        private val state: TransactionState,
        private val calls: SessionCalls,
        private val plan: TransactionPlan,
    ) {
        private val options: TransactionOptions = plan.options
        private val limits: TransactionSettings.Limited = TransactionSettings.limits(options, applicationName)

        suspend fun <T> run(block: suspend Transaction.() -> T): Outcome<Commit<T>, DatabaseFailure> {
            val begin = SessionBegin(
                isolation = options.isolation,
                isReadOnly = options.isReadOnly,
                settings = limits.settings + plan.scope.settings,
                schema = plan.scope.schema,
            )
            return when (val begun = calls.call(Phase.Execute) { session -> session.begin(begin) }) {
                is Outcome.Success -> executed(block)
                is Outcome.Failure -> abandoned(Tenancy.failureOf(scope = plan.scope, failure = begun.failure))
            }
        }

        private suspend fun <T> executed(block: suspend Transaction.() -> T): Outcome<Commit<T>, DatabaseFailure> {
            val transaction = RunningTransaction(
                state = state,
                calls = calls,
                telemetry = telemetry,
                fetchSize = fetchSize,
                isReadOnly = options.isReadOnly,
                tenant = plan.scope.tenant,
                isolation = options.isolation,
                statementTimeout = limits.statementTimeout,
                lockTimeout = limits.lockTimeout,
            )
            var isSettled = false
            try {
                val value = try {
                    withContext(AmbientTransaction(transaction, this@TransactionRunner)) { transaction.block() }
                } catch (abort: Abort) {
                    state.fail(abort.failure)
                    null
                }
                val outcome = finished(value)
                isSettled = true
                return outcome
            } finally {
                if (!isSettled) withContext(NonCancellable) { rollback() }
            }
        }

        @Suppress("UNCHECKED_CAST")
        private suspend fun <T> finished(value: T?): Outcome<Commit<T>, DatabaseFailure> {
            val failure = state.failure ?: return committed(value as T)
            return abandoned(failure)
        }

        private suspend fun <T> committed(value: T): Outcome<Commit<T>, DatabaseFailure> =
            when (val committed = calls.call(Phase.Commit) { session -> session.commit() }) {
                is Outcome.Success -> Outcome.Success(Commit(value, positionOf()))
                is Outcome.Failure -> uncommitted(value, committed.failure)
            }

        private suspend fun positionOf(): Position? {
            if (options.isReadOnly || !options.isPositionTracked) return null
            val head = calls.settle(Phase.Execute) { session -> session.run(::headOf) }
            val known = (head as? Outcome.Success)?.value
            return known ?: Position.UNKNOWN
        }

        private fun headOf(connection: Connection): Position? = connection.createStatement().use { statement ->
            statement.executeQuery(HEAD).use { rows ->
                val head = rows.takeIf { found -> found.next() }?.getString(1)
                head?.let(Position::parseOrNull)
            }
        }

        private fun <T> uncommitted(value: T, failure: DatabaseFailure): Outcome<Commit<T>, DatabaseFailure> {
            state.fail(failure)
            if (!RetryPolicy.isRolledBack(failure)) state.consume()
            val isHarmless = options.isReadOnly && failure !is DatabaseFailure.Server
            if (isHarmless) return Outcome.Success(Commit(value, position = null))
            return Outcome.Failure(failure)
        }

        private suspend fun abandoned(failure: DatabaseFailure): Outcome<Nothing, DatabaseFailure> {
            state.fail(failure)
            rollback()
            return Outcome.Failure(failure)
        }

        private suspend fun rollback() {
            if (state.isPoisoned) return
            val rolledBack = calls.settle(Phase.Execute) { session -> session.rollback() }
            if (rolledBack is Outcome.Failure) state.poison()
        }
    }

    private companion object {
        private const val HEAD: String = "select pg_current_wal_lsn()::text"
        private val EXPIRED: DatabaseFailure = DatabaseFailure.Timeout(TimeoutKind.Deadline, Phase.Admission)
        private val ABANDONED: DatabaseFailure = DatabaseFailure.Connection(Phase.Execute)
    }
}
