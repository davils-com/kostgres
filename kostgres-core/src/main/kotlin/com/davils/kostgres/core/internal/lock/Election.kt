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

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.internal.telemetry.Telemetry
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration

internal class Election(
    private val name: String,
    private val locks: SessionLocks,
    private val telemetry: Telemetry,
    private val heartbeat: Duration,
    private val retry: Duration,
    val isLeading: MutableStateFlow<Boolean>,
) {
    private val key: LockKey = LockKey.of(ELECTION_PREFIX + name)

    suspend fun run() {
        try {
            while (coroutineContext.isActive) {
                contend()
                delay(retry)
            }
        } finally {
            led(false)
        }
    }

    private suspend fun contend() {
        val hold = when (val held = locks.hold()) {
            is Outcome.Success -> held.value
            is Outcome.Failure -> return
        }
        var isLocked = false
        try {
            val attempt = hold.tryLock(key, LockMode.Exclusive)
            isLocked = attempt is Outcome.Success && attempt.value
            if (isLocked) lead(hold)
        } finally {
            led(false)
            hold.release(key.takeIf { isLocked }, LockMode.Exclusive)
        }
    }

    private suspend fun lead(hold: SessionHold) {
        led(true)
        while (coroutineContext.isActive) {
            delay(heartbeat)
            if (hold.ping() is Outcome.Failure) return
        }
    }

    private fun led(isLeading: Boolean) {
        val previous = this.isLeading.value
        this.isLeading.value = isLeading
        if (previous != isLeading) telemetry.leadership(name, isLeading)
    }

    private companion object {
        private const val ELECTION_PREFIX: String = "kostgres.election."
    }
}
