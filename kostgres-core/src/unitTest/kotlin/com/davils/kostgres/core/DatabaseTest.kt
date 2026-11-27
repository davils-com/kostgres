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

package com.davils.kostgres.core

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.fixture.Issuer
import com.davils.kostgres.core.fixture.ScriptedPool
import com.davils.kostgres.core.fixture.failedAs
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.testing.pki.TestPki
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class DatabaseTest : FunSpec({
    context("a database") {
        test("connects, judges its health and refuses everything once closed") {
            scripted(this) { database ->
                database.connect().shouldBeInstanceOf<Outcome.Success<ServerInfo>>()
                database.check() shouldBe Health.Up
                database.toString() shouldContain "Ready"
                database.close()
                database.close()
                database.connect() shouldBe Outcome.Failure(DatabaseFailure.Closed)
                database.check() shouldBe Health.down(ReasonCode.Reported)
                database.rotateTls() shouldBe Outcome.Failure(DatabaseFailure.Closed)
                database.transaction {} shouldBe Outcome.Failure(DatabaseFailure.Closed)
            }
        }

        test("drains once every connection is back and gives up after its timeout") {
            scripted(this) { database ->
                database.drain(1.seconds) shouldBe true
                val started = CompletableDeferred<Unit>()
                val released = CompletableDeferred<Unit>()
                val running = async {
                    database.transaction {
                        started.complete(Unit)
                        released.await()
                    }
                }
                started.await()
                database.drain(50.milliseconds) shouldBe false
                released.complete(Unit)
                running.await()
                database.drain(1.seconds) shouldBe true
            }
        }

        test("refuses options that break their rules") {
            scripted(this) { database ->
                database
                    .transaction(
                        options = { statementTimeout = Duration.ZERO },
                    ) {}
                    .failedAs<DatabaseFailure.Invalid>()
            }
        }
    }

    context("the rotation of TLS") {
        test("is refused without TLS and replaces the connections with it") {
            scripted(this) { database ->
                database.rotateTls() shouldBe Outcome.Failure(
                    DatabaseFailure.Unsupported(UnsupportedReason.TlsDisabled),
                )
            }
            val pool = ScriptedPool()
            scripted(this, primary = pool, context = TestPki.shared.context()) { database ->
                database.rotateTls() shouldBe Outcome.Success(Unit)
                pool.retired.get() shouldBe 1
            }
        }
    }

    context("the rotation of credentials") {
        test("replaces the connections of every pool once the server refused the old ones") {
            val pool = ScriptedPool()
            pool.next { DriverOutcome.Failed(DriverFailure.Answered(state = "28P01")) }
            val registry = meterRegistry()
            val busScope = CoroutineScope(Job())
            val bus = testEventBus(busScope)
            scripted(
                this,
                primary = pool,
                configure = {
                    credentials = Issuer(Clock.System)
                    telemetry {
                        meters = registry
                        events = bus
                    }
                },
            ) { database ->
                database.transaction { 1 } shouldBe Outcome.Success(1)
                withTimeout(5.seconds) {
                    while (pool.retired.get() < 2) delay(10.milliseconds)
                }
                pool.retired.get() shouldBeGreaterThanOrEqual 2
            }
            busScope.cancel()
        }
    }
})
