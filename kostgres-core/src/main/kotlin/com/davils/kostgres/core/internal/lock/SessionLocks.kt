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

package com.davils.kostgres.core.internal.lock

import com.davils.kore.core.budget.Deadline
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.node.Node
import com.davils.kostgres.core.internal.pool.PoolBorrow
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import com.davils.kostgres.core.lock.SessionLockOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class SessionLocks(
    private val primary: Node,
    private val dispatcher: CoroutineDispatcher,
    private val classifier: FailureClassifier,
    private val timeSource: TimeSource,
) {
    suspend fun hold(node: Node = primary): Outcome<SessionHold, DatabaseFailure> = when (val borrow = node.borrow()) {
        is PoolBorrow.Refused -> Outcome.Failure(borrow.failure)
        is PoolBorrow.Borrowed -> Outcome.Success(holdOf(node, borrow))
    }

    private fun holdOf(node: Node, borrow: PoolBorrow.Borrowed): SessionHold =
        SessionHold(node = node, session = borrow.session, dispatcher = dispatcher, classifier = classifier)

    suspend fun <T> locked(
        key: LockKey,
        options: SessionLockOptions,
        block: suspend () -> T,
    ): Outcome<T, DatabaseFailure> = when (val held = hold()) {
        is Outcome.Success -> lockedOn(hold = held.value, key = key, options = options, block = block)
        is Outcome.Failure -> held
    }

    private suspend fun <T> lockedOn(
        hold: SessionHold,
        key: LockKey,
        options: SessionLockOptions,
        block: suspend () -> T,
    ): Outcome<T, DatabaseFailure> {
        var isLocked = false
        try {
            val acquired = acquired(hold = hold, key = key, mode = options.mode, wait = options.wait)
            isLocked = acquired is Outcome.Success
            return when (acquired) {
                is Outcome.Success -> watched(hold = hold, heartbeat = options.heartbeat, block = block)
                is Outcome.Failure -> acquired
            }
        } finally {
            withContext(NonCancellable) { hold.release(key.takeIf { isLocked }, options.mode) }
        }
    }

    private suspend fun <T> watched(
        hold: SessionHold,
        heartbeat: Duration,
        block: suspend () -> T,
    ): Outcome<T, DatabaseFailure> = coroutineScope {
        val lost = CompletableDeferred<DatabaseFailure>()
        val watch = launch { lost.complete(lossOf(hold, heartbeat)) }
        val work = async { block() }
        try {
            select {
                work.onAwait { value -> Outcome.Success(value) }
                lost.onAwait { failure ->
                    work.cancelAndJoin()
                    Outcome.Failure(failure)
                }
            }
        } finally {
            watch.cancel()
        }
    }

    private suspend fun lossOf(hold: SessionHold, heartbeat: Duration): DatabaseFailure {
        var ping: Outcome<Unit, DatabaseFailure> = Outcome.Success(Unit)
        while (ping is Outcome.Success) {
            delay(heartbeat)
            ping = hold.ping()
        }
        return (ping as Outcome.Failure).failure
    }

    private suspend fun acquired(
        hold: SessionHold,
        key: LockKey,
        mode: LockMode,
        wait: Duration,
    ): Outcome<Unit, DatabaseFailure> {
        val deadline = Deadline.after(wait, timeSource)
        var pause = FIRST_PAUSE
        var outcome = attempted(hold = hold, key = key, mode = mode, deadline = deadline, wait = wait)
        while (outcome == null) {
            delay(deadline.within(pause))
            pause = (pause * 2).coerceAtMost(LAST_PAUSE)
            outcome = attempted(hold = hold, key = key, mode = mode, deadline = deadline, wait = wait)
        }
        return outcome
    }

    private suspend fun attempted(
        hold: SessionHold,
        key: LockKey,
        mode: LockMode,
        deadline: Deadline,
        wait: Duration,
    ): Outcome<Unit, DatabaseFailure>? = when (val attempt = hold.tryLock(key, mode)) {
        is Outcome.Failure -> attempt
        is Outcome.Success -> grantedOrExpired(attempt.value, deadline, wait)
    }

    private fun grantedOrExpired(
        isGranted: Boolean,
        deadline: Deadline,
        wait: Duration,
    ): Outcome<Unit, DatabaseFailure>? {
        if (isGranted) return Outcome.Success(Unit)
        val expired = Outcome.Failure(DatabaseFailure.Timeout(TimeoutKind.Lock, Phase.Execute, wait))
        return expired.takeIf { deadline.isExpired }
    }

    private companion object {
        private val FIRST_PAUSE: Duration = 50.milliseconds
        private val LAST_PAUSE: Duration = 1.seconds
    }
}
