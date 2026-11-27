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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.core.internal.transaction

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.copy.CopyStatement
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.session.GuardedConnection
import com.davils.kostgres.core.internal.session.SessionApi
import com.davils.kostgres.core.internal.statement.Collected
import com.davils.kostgres.core.internal.statement.Cursor
import com.davils.kostgres.core.internal.statement.Executions
import com.davils.kostgres.core.internal.telemetry.Telemetry
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import com.davils.kostgres.core.statement.Batch
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.core.transaction.Isolation
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import java.sql.Connection
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration

@OptIn(ExperimentalAtomicApi::class)
internal class RunningTransaction(
    val state: TransactionState,
    private val calls: SessionCalls,
    private val telemetry: Telemetry,
    private val fetchSize: Int,
    override val isReadOnly: Boolean,
    override val tenant: String?,
    val isolation: Isolation,
    statementTimeout: Duration,
    lockTimeout: Duration,
) : Transaction {
    private val depth = AtomicInt(0)

    var statementTimeout: Duration = statementTimeout
        private set

    var lockTimeout: Duration = lockTimeout
        private set

    override fun <T> Outcome<T, DatabaseFailure>.bind(): T = when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> throw Abort(failure)
    }

    override suspend fun execute(statement: Statement): Outcome<Long, DatabaseFailure> =
        traced(statement.kind) { session -> session.run { connection -> Executions.execute(connection, statement) } }

    override suspend fun <T> query(statement: Statement, row: (Row) -> T): Outcome<List<T>, DatabaseFailure> {
        val collected = traced(statement.kind) { session ->
            session.run { connection -> Executions.query(connection, statement, row) }
        }
        return when (collected) {
            is Outcome.Success -> complete(collected.value)
            is Outcome.Failure -> collected
        }
    }

    override suspend fun <T : Any> single(statement: Statement, row: (Row) -> T): Outcome<T?, DatabaseFailure> = traced(
        statement.kind,
    ) { session -> session.run { connection -> Executions.single(connection, statement, row) } }

    override suspend fun batch(batch: Batch): Outcome<List<Long>, DatabaseFailure> =
        traced(batch.kind) { session -> session.run { connection -> Executions.batch(connection, batch) } }

    override fun <T> rows(statement: Statement, fetchSize: Int?, row: (Row) -> T): Flow<T> {
        val size = fetchSize ?: this.fetchSize
        require(size in 1..Limits.MAX_FETCH_SIZE) { "A fetch size is between 1 and ${Limits.MAX_FETCH_SIZE}" }
        return flow {
            val opened = performed { session ->
                session.run { connection -> Executions.open(connection, statement, size) }
            }
            val cursor = opened.bind()
            try {
                streamed(cursor = cursor, size = size, row = row)
            } finally {
                withContext(NonCancellable) {
                    calls.settle(Phase.Execute) { session -> session.run { cursor.close() } }
                }
            }
        }
    }

    override suspend fun copyIn(statement: CopyStatement, source: RawSource): Outcome<Long, DatabaseFailure> {
        state.consume()
        return traced(
            COPY,
        ) { session -> session.run { connection -> Executions.copyIn(connection, statement, source) } }
    }

    override suspend fun copyOut(statement: CopyStatement, sink: RawSink): Outcome<Long, DatabaseFailure> {
        state.consume()
        return traced(COPY) { session -> session.run { connection -> Executions.copyOut(connection, statement, sink) } }
    }

    override suspend fun <T> savepoint(block: suspend Transaction.() -> T): Outcome<T, DatabaseFailure> {
        if (depth.incrementAndFetch() > Limits.MAX_SAVEPOINT_DEPTH) {
            depth.decrementAndFetch()
            return recorded(Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.SavepointDepth)))
        }
        try {
            val name = state.nextSavepoint()
            return when (val opened = command(SAVEPOINT + name)) {
                is Outcome.Success -> inside(name, block)
                is Outcome.Failure -> opened
            }
        } finally {
            depth.decrementAndFetch()
        }
    }

    override suspend fun lock(key: LockKey, mode: LockMode): Outcome<Unit, DatabaseFailure> =
        performed { session -> session.run { connection -> AdvisoryLocks.acquire(connection, key, mode) } }

    override suspend fun tryLock(key: LockKey, mode: LockMode): Outcome<Boolean, DatabaseFailure> =
        performed { session -> session.run { connection -> AdvisoryLocks.attempt(connection, key, mode) } }

    @DavilsInternal
    @Suppress("MissingUseCall")
    override suspend fun <T> connection(block: (Connection) -> T): Outcome<T, DatabaseFailure> =
        performed { session -> session.run { connection -> block(GuardedConnection.of(connection)) } }

    @DavilsInternal
    override fun consumedInput() {
        state.consume()
    }

    suspend fun limited(statement: Duration, lock: Duration): Outcome<Unit, DatabaseFailure> {
        val settings = buildMap {
            if (statement != statementTimeout) {
                put(key = TransactionSettings.STATEMENT_TIMEOUT, value = TransactionSettings.of(statement))
            }
            if (lock != lockTimeout) put(key = TransactionSettings.LOCK_TIMEOUT, value = TransactionSettings.of(lock))
        }
        if (settings.isEmpty()) return Outcome.Success(Unit)
        val applied = performed { session -> session.settings(settings) }
        if (applied is Outcome.Success) {
            statementTimeout = statement
            lockTimeout = lock
        }
        return applied
    }

    private suspend fun <T> FlowCollector<T>.streamed(cursor: Cursor, size: Int, row: (Row) -> T) {
        var isMore = true
        while (isMore) {
            val fetched = performed { session -> session.run { cursor.fetch(size, row) } }
            val rows = fetched.bind()
            if (rows.isNotEmpty()) state.consume()
            rows.forEach { value -> emit(value) }
            isMore = rows.size == size
        }
    }

    private fun <T> complete(collected: Collected<T>): Outcome<List<T>, DatabaseFailure> {
        if (collected.isComplete) return Outcome.Success(collected.values)
        return recorded(Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.ResultTooLarge)))
    }

    private suspend fun command(sql: String): Outcome<Unit, DatabaseFailure> =
        performed { session -> session.run { connection -> run(connection, sql) } }

    private fun run(connection: Connection, sql: String) {
        connection.createStatement().use { statement -> statement.execute(sql) }
    }

    private suspend fun <T> traced(
        kind: String,
        action: (SessionApi) -> DriverOutcome<T>,
    ): Outcome<T, DatabaseFailure> {
        val span = telemetry.statement(kind) ?: return performed(action)
        val outcome = performed(action)
        telemetry.ended(span, (outcome as? Outcome.Failure)?.failure)
        return outcome
    }

    private suspend fun <T> performed(action: (SessionApi) -> DriverOutcome<T>): Outcome<T, DatabaseFailure> {
        val earlier = state.failure
        if (earlier != null) return Outcome.Failure(earlier)
        return recorded(calls.call(Phase.Execute, action))
    }

    private suspend fun <T> inside(name: String, block: suspend Transaction.() -> T): Outcome<T, DatabaseFailure> {
        var isSettled = false
        try {
            val outcome = try {
                concluded(name, block())
            } catch (aborted: Abort) {
                rolledBack(name)
                Outcome.Failure(aborted.failure)
            }
            isSettled = true
            return outcome
        } finally {
            if (!isSettled) withContext(NonCancellable) { rolledBack(name) }
        }
    }

    private suspend fun <T> concluded(name: String, value: T): Outcome<T, DatabaseFailure> {
        val failure = state.failure ?: return released(name, value)
        rolledBack(name)
        return Outcome.Failure(failure)
    }

    private suspend fun <T> released(name: String, value: T): Outcome<T, DatabaseFailure> =
        when (val released = command(RELEASE + name)) {
            is Outcome.Success -> Outcome.Success(value)
            is Outcome.Failure -> released
        }

    private suspend fun rolledBack(name: String) {
        if (state.isPoisoned) return
        val reverted = calls.call(
            Phase.Execute,
        ) { session -> session.run { connection -> run(connection, ROLLBACK_TO + name) } }
        if (reverted is Outcome.Success) state.recover()
        recorded(reverted)
    }

    private fun <T> recorded(outcome: Outcome<T, DatabaseFailure>): Outcome<T, DatabaseFailure> {
        if (outcome is Outcome.Failure) state.fail(outcome.failure)
        return outcome
    }

    private companion object {
        private const val COPY: String = "copy"
        private const val SAVEPOINT: String = "savepoint "
        private const val RELEASE: String = "release savepoint "
        private const val ROLLBACK_TO: String = "rollback to savepoint "
    }
}
