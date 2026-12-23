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

package com.davils.kostgres.core.internal.credentials

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kostgres.core.BackgroundLoop
import com.davils.kostgres.core.fixture.Issuer
import com.davils.kostgres.core.fixture.LIFETIME
import com.davils.kostgres.core.fixture.quietLoop
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val START: Instant = Instant.fromEpochSeconds(1_800_000_000)
private val AHEAD = 1.minutes

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.clock(): Clock = object : Clock {
    override fun now(): Instant = START + currentTime.milliseconds
}

private fun cacheOf(
    issuer: Issuer,
    clock: Clock,
    rotations: MutableList<Boolean> = mutableListOf(),
    loop: BackgroundLoop = quietLoop(),
): CredentialsCache = CredentialsCache(
    provider = issuer,
    refreshAhead = AHEAD,
    clock = clock,
    loop = loop,
    onRotated = { refused -> rotations += refused },
)

@OptIn(ExperimentalCoroutinesApi::class)
class CredentialsCacheTest : FunSpec({
    context("the current credentials") {
        test("are fetched once and shared until they are due") {
            runTest {
                val issuer = Issuer(clock())
                val cache = cacheOf(issuer, clock())

                cache.current() shouldBeSameInstanceAs cache.current()
                issuer.issued shouldBe 1
            }
        }

        test("are fetched again once they are due, reporting the rotation") {
            runTest {
                val rotations = mutableListOf<Boolean>()
                val issuer = Issuer(clock())
                val cache = cacheOf(issuer, clock(), rotations)
                cache.current()
                advanceTimeBy(LIFETIME - AHEAD)

                cache.current()
                issuer.issued shouldBe 2
                rotations shouldBe listOf(false)
            }
        }

        test("are refreshed at once after the server refused them") {
            runTest {
                val rotations = mutableListOf<Boolean>()
                val issuer = Issuer(clock())
                val cache = cacheOf(issuer, clock(), rotations)
                cache.current()

                cache.refresh(isRefused = true)
                rotations shouldBe listOf(true)
            }
        }
    }

    context("the usable credentials") {
        test("are none before the first fetch and none once they expired") {
            runTest {
                val issuer = Issuer(clock())
                val cache = cacheOf(issuer, clock())

                cache.usable shouldBe null
                val fetched = cache.current()
                cache.usable shouldBeSameInstanceAs fetched
                advanceTimeBy(LIFETIME)
                cache.usable shouldBe null
            }
        }
    }

    context("the renewal") {
        test("fetches new credentials before the old ones expire, while nothing asks for them") {
            runTest {
                val issuer = Issuer(clock())
                val cache = cacheOf(issuer, clock())
                cache.current()
                val renewal = backgroundScope.launch { cache.renewing() }
                runCurrent()
                advanceTimeBy(LIFETIME - AHEAD + 1.seconds)

                issuer.issued shouldBe 2
                cache.usable shouldBe cache.current()
                renewal.cancel()
            }
        }

        test("tries again after a pause when the provider fails") {
            runTest {
                val issuer = Issuer(clock())
                val cache = cacheOf(issuer, clock())
                cache.current()
                issuer.isFailing = true
                backgroundScope.launch { cache.renewing() }
                advanceTimeBy(LIFETIME - AHEAD + 1.milliseconds)
                issuer.isFailing = false
                advanceTimeBy(2.seconds)

                issuer.issued shouldBe 2
            }
        }

        test("reports an outage of the provider once, and the next outage again") {
            runTest {
                val reported = mutableListOf<Throwable>()
                val issuer = Issuer(clock())
                val cache = cacheOf(issuer, clock(), loop = BackgroundLoop { cause -> reported += cause })
                cache.current()
                issuer.isFailing = true
                backgroundScope.launch { cache.renewing() }
                advanceTimeBy(LIFETIME - AHEAD + 5.seconds)
                reported.size shouldBe 1

                issuer.isFailing = false
                advanceTimeBy(2.seconds)
                issuer.isFailing = true
                advanceTimeBy(LIFETIME)
                reported.size shouldBe 2
            }
        }

        test("hands on a failure of the provider to the caller that asked") {
            runTest {
                val issuer = Issuer(clock())
                issuer.isFailing = true

                shouldThrow<IllegalStateException> { cacheOf(issuer, clock()).current() }
            }
        }

        test("keeps the due credentials while they are valid and the provider fails") {
            runTest {
                val issuer = Issuer(clock())
                val cache = cacheOf(issuer, clock())
                val fetched = cache.current()
                issuer.isFailing = true
                advanceTimeBy(LIFETIME - AHEAD)

                cache.current() shouldBeSameInstanceAs fetched
                advanceTimeBy(AHEAD)
                shouldThrow<IllegalStateException> { cache.current() }
            }
        }
    }
})
