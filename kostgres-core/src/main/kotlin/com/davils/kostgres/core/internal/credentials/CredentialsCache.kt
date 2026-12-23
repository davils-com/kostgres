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

@file:OptIn(DavilsExperimental::class)

package com.davils.kostgres.core.internal.credentials

import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.SingleFlight
import com.davils.kore.core.failure.attempted
import com.davils.kostgres.core.BackgroundLoop
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.credentials.CredentialsProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(DavilsInternal::class)
internal class CredentialsCache(
    private val provider: CredentialsProvider,
    private val refreshAhead: Duration,
    private val clock: Clock,
    private val loop: BackgroundLoop,
    private val onRotated: (isRefused: Boolean) -> Unit,
) {
    private val current = MutableStateFlow<Credentials?>(null)
    private val flight = SingleFlight<Boolean, Credentials>()

    val usable: Credentials? get() = current.value?.takeUnless(::isExpired)

    suspend fun current(): Credentials {
        val known = current.value
        if (known != null && !isDue(known)) return known
        return refreshedOr(fallback = known?.takeUnless(::isExpired))
    }

    private suspend fun refreshedOr(fallback: Credentials?): Credentials {
        val refreshed = attempted { refresh(isRefused = false) }
        return refreshed.getOrElse { failure -> fallback ?: throw failure }
    }

    suspend fun refresh(isRefused: Boolean): Credentials = flight.run(isRefused) {
        val fresh = provider.credentials()
        val previous = current.value
        current.value = fresh
        if (previous != null && previous != fresh) onRotated(isRefused)
        fresh
    }

    suspend fun renewing() {
        while (true) {
            val known = current.filterNotNull().first()
            awaitDue(known)
            renewed(known)
        }
    }

    private suspend fun awaitDue(known: Credentials) {
        val expiry = known.expiresAt
        if (expiry == null) {
            current.first { credentials -> credentials !== known }
            return
        }
        delay(expiry - refreshAhead - clock.now())
    }

    private suspend fun renewed(known: Credentials) {
        if (current.value !== known) return
        val renewed = loop.attempt { refresh(isRefused = false) }
        val fresh = renewed.getOrNull()
        if (fresh == null || isDue(fresh)) delay(RETRY)
    }

    private fun isDue(credentials: Credentials): Boolean {
        val expiry = credentials.expiresAt ?: return false
        return clock.now() >= expiry - refreshAhead
    }

    private fun isExpired(credentials: Credentials): Boolean {
        val expiry = credentials.expiresAt ?: return false
        return clock.now() >= expiry
    }

    private companion object {
        private val RETRY: Duration = 1.seconds
    }
}
