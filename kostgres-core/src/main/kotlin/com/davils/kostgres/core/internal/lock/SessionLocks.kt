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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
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
        is PoolBorrow.Borrowed -> Outcome.Success(SessionHold(node, borrow.session, dispatcher, classifier))
    }

    suspend fun <T> locked(
        key: LockKey,
        mode: LockMode,
        wait: Duration,
        block: suspend () -> T,
    ): Outcome<T, DatabaseFailure> {
        val hold = when (val held = hold()) {
            is Outcome.Success -> held.value
            is Outcome.Failure -> return held
        }
        var isLocked = false
        try {
            val acquired = acquired(hold, key, mode, wait)
            if (acquired is Outcome.Failure) return acquired
            isLocked = true
            return Outcome.Success(block())
        } finally {
            hold.release(key.takeIf { isLocked }, mode)
        }
    }

    private suspend fun acquired(
        hold: SessionHold,
        key: LockKey,
        mode: LockMode,
        wait: Duration,
    ): Outcome<Unit, DatabaseFailure> {
        val deadline = Deadline.after(wait, timeSource)
        var pause = FIRST_PAUSE
        while (true) {
            when (val attempt = hold.tryLock(key, mode)) {
                is Outcome.Failure -> return attempt
                is Outcome.Success -> if (attempt.value) return Outcome.Success(Unit)
            }
            if (deadline.isExpired) {
                return Outcome.Failure(
                    DatabaseFailure.Timeout(TimeoutKind.Lock, Phase.Execute, wait),
                )
            }
            delay(deadline.within(pause))
            pause = (pause * 2).coerceAtMost(LAST_PAUSE)
        }
    }

    private companion object {
        private val FIRST_PAUSE: Duration = 50.milliseconds
        private val LAST_PAUSE: Duration = 1.seconds
    }
}
