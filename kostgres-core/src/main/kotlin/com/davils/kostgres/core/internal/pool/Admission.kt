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

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration

internal class Admission(size: Int) {
    private val permits = Semaphore(size)
    private val pending = AtomicInt(0)

    val waiting: Int get() = pending.load()

    suspend fun enter(timeout: Duration): Boolean {
        pending.incrementAndFetch()
        var isEntered = false
        var isAnswered = false
        try {
            withTimeoutOrNull(timeout) {
                permits.acquire()
                isEntered = true
            }
            isAnswered = true
            return isEntered
        } finally {
            pending.decrementAndFetch()
            if (isEntered && !isAnswered) permits.release()
        }
    }

    fun leave() {
        permits.release()
    }
}
