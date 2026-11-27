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

@file:OptIn(DavilsExperimental::class, ExperimentalAtomicApi::class)

package com.davils.kostgres.core.internal.credentials

import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kore.core.concurrency.SingleFlight
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.credentials.CredentialsProvider
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock
import kotlin.time.Duration

internal class CredentialsCache(
    private val provider: CredentialsProvider,
    private val refreshAhead: Duration,
    private val clock: Clock,
    private val onRotated: (isRefused: Boolean) -> Unit,
) {
    private val current = AtomicReference<Credentials?>(null)
    private val flight = SingleFlight<Boolean, Credentials>()

    val latest: Credentials? get() = current.load()

    suspend fun current(): Credentials {
        val known = current.load()
        if (known != null && !isDue(known)) return known
        return refresh(isRefused = false)
    }

    suspend fun refresh(isRefused: Boolean): Credentials = flight.run(isRefused) {
        val fresh = provider.credentials()
        val previous = current.exchange(fresh)
        if (previous != null && previous != fresh) onRotated(isRefused)
        fresh
    }

    private fun isDue(credentials: Credentials): Boolean {
        val expiry = credentials.expiresAt ?: return false
        return clock.now() >= expiry - refreshAhead
    }
}
