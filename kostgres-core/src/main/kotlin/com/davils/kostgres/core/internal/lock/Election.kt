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

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.core.backoff.Backoff
import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.delayBefore
import com.davils.kontinuity.core.backoff.exponential
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.BackgroundLoop
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.internal.telemetry.Telemetry
import com.davils.kostgres.core.lock.ElectionOptions
import com.davils.kostgres.core.lock.Leadership
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlin.time.Duration

@OptIn(DavilsInternal::class)
internal class Election(
    private val key: LockKey,
    private val locks: SessionLocks,
    private val telemetry: Telemetry,
    private val options: ElectionOptions,
    private val entropy: Entropy,
    private val state: MutableStateFlow<Leadership>,
    private val loop: BackgroundLoop,
) {
    private val backoff: Backoff = growing(options)

    suspend fun run() {
        try {
            var attempt = FIRST_ATTEMPT
            var pause = Duration.ZERO
            var round = contained()
            while (round != Round.Ended) {
                attempt = nextAttempt(round, attempt)
                pause = delayed(attempt, pause)
                delay(pause)
                round = contained()
            }
        } finally {
            publish(Leadership.Resigned)
        }
    }

    private fun delayed(attempt: Int, pause: Duration): Duration =
        backoff.delayBefore(attempt = attempt, previous = pause, entropy = entropy)

    private fun growing(options: ElectionOptions): Backoff {
        val exponential = exponential(initial = options.retry, maximum = options.maxRetry)
        return exponential.jittered(Jitter.Full)
    }

    private fun nextAttempt(round: Round, attempt: Int): Int {
        if (round == Round.Led) return FIRST_RETRY
        return attempt + 1
    }

    private suspend fun contained(): Round {
        val round = loop.attempt { contend() }
        return round.getOrDefault(Round.Lost)
    }

    private suspend fun contend(): Round = when (val held = locks.hold()) {
        is Outcome.Failure -> roundAfter(held.failure)
        is Outcome.Success -> contested(held.value)
    }

    private fun roundAfter(failure: DatabaseFailure): Round {
        if (failure == DatabaseFailure.Closed) return Round.Ended
        return Round.Lost
    }

    private suspend fun contested(hold: SessionHold): Round {
        var isLocked = false
        try {
            val attempt = hold.tryLock(key, LockMode.Exclusive)
            isLocked = attempt is Outcome.Success && attempt.value
            if (isLocked) lead(hold)
            return roundOf(isLocked)
        } finally {
            publish(Leadership.Candidate)
            withContext(NonCancellable) { hold.release(key.takeIf { isLocked }, LockMode.Exclusive) }
        }
    }

    private fun roundOf(isLocked: Boolean): Round {
        if (isLocked) return Round.Led
        return Round.Lost
    }

    private suspend fun lead(hold: SessionHold) {
        publish(Leadership.Leader)
        var ping: Outcome<Unit, DatabaseFailure> = Outcome.Success(Unit)
        while (ping is Outcome.Success) {
            delay(options.heartbeat)
            ping = hold.ping()
        }
    }

    private fun publish(leadership: Leadership) {
        val previous = state.value
        if (previous == leadership || previous == Leadership.Resigned) return
        state.value = leadership
        val isLeading = leadership == Leadership.Leader
        if (isLeading != (previous == Leadership.Leader)) telemetry.leadership(key.toString(), isLeading)
    }

    private enum class Round {
        Led,
        Lost,
        Ended,
    }

    private companion object {
        private const val FIRST_ATTEMPT: Int = 1
        private const val FIRST_RETRY: Int = 2
    }
}
