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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kostgres.core.internal.pool

import com.davils.kore.core.budget.Deadline
import com.davils.kore.core.failure.attempted
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.internal.credentials.CredentialsCache
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.session.SessionApi
import com.davils.kostgres.core.pool.PoolConfiguration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.TimeSource

internal class ConnectionPool(
    private val configuration: PoolConfiguration,
    private val api: PoolApi,
    private val credentials: CredentialsCache,
    private val dispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
    private val timeSource: TimeSource,
    private val classifier: FailureClassifier,
) {
    private val admission = Admission(configuration.maxSize)
    private val closed = AtomicBoolean(false)
    private val borrowed = MutableStateFlow(0)

    val inUse: StateFlow<Int> = borrowed.asStateFlow()

    suspend fun borrow(): PoolBorrow {
        if (closed.load()) return PoolBorrow.Refused(DatabaseFailure.Closed)
        val deadline = Deadline.after(configuration.borrowTimeout, timeSource)
        if (!admission.enter(deadline.remaining)) return PoolBorrow.Refused(exhausted())
        var isLent = false
        try {
            val borrow = admitted(deadline)
            isLent = borrow is PoolBorrow.Borrowed
            return borrow
        } finally {
            if (!isLent) admission.leave()
        }
    }

    suspend fun release(session: SessionApi, isReusable: Boolean) {
        try {
            withContext(NonCancellable + dispatcher) { returned(session, isReusable) }
        } finally {
            borrowed.update { count -> count - 1 }
            admission.leave()
        }
    }

    suspend fun retire() {
        withContext(NonCancellable + dispatcher) { api.retire() }
    }

    fun gauges(): PoolGauges {
        val sizes = api.sizes()
        return PoolGauges(inUse = borrowed.value, waiting = admission.waiting, open = sizes.open, idle = sizes.idle)
    }

    fun close() {
        if (!closed.compareAndSet(expectedValue = false, newValue = true)) return
        api.close()
    }

    private suspend fun admitted(deadline: Deadline): PoolBorrow {
        val known = attempted { credentials.current() }
        if (known.isFailure) return PoolBorrow.Refused(DatabaseFailure.Connection(Phase.Connect))
        val first = obtained(deadline) ?: return PoolBorrow.Refused(exhausted())
        val outcome = renewed(first, deadline) ?: return PoolBorrow.Refused(exhausted())
        return when (outcome) {
            is DriverOutcome.Done -> lent(outcome.value)
            is DriverOutcome.Failed -> PoolBorrow.Refused(refusalOf(outcome.failure))
        }
    }

    private suspend fun renewed(first: DriverOutcome<SessionApi>, deadline: Deadline): DriverOutcome<SessionApi>? {
        if (!isLoginRejected(first)) return first
        val refreshed = attempted { credentials.refresh(isRefused = true) }
        if (refreshed.isFailure) return first
        retire()
        return obtained(deadline)
    }

    private suspend fun obtained(deadline: Deadline): DriverOutcome<SessionApi>? {
        val pending = scope.async(dispatcher) { api.borrow() }
        var isTaken = false
        try {
            val outcome = withTimeoutOrNull(deadline.remaining) { pending.await() }
            isTaken = outcome != null
            return outcome
        } finally {
            if (!isTaken) pending.invokeOnCompletion { abandoned(pending) }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun abandoned(pending: Deferred<DriverOutcome<SessionApi>>) {
        if (pending.isCancelled) return
        val outcome = pending.getCompleted()
        if (outcome is DriverOutcome.Done) outcome.value.close()
    }

    private fun lent(session: SessionApi): PoolBorrow {
        borrowed.update { count -> count + 1 }
        return PoolBorrow.Borrowed(session)
    }

    private fun refusalOf(failure: DriverFailure): DatabaseFailure {
        if (failure is DriverFailure.TimedOut) return exhausted()
        return classifier.classify(failure, Phase.Connect)
    }

    private fun exhausted(): DatabaseFailure =
        DatabaseFailure.Timeout(TimeoutKind.Borrow, Phase.Admission, configuration.borrowTimeout)

    private fun isLoginRejected(outcome: DriverOutcome<SessionApi>): Boolean {
        val failure = (outcome as? DriverOutcome.Failed)?.failure as? DriverFailure.Answered ?: return false
        return failure.state == Condition.InvalidPassword.state
    }

    private fun returned(session: SessionApi, isReusable: Boolean) {
        if (isReusable) return session.close()
        session.discard()
    }
}
