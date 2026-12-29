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

package com.davils.kostgres.core.internal.telemetry

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.trace.SpanOutcome
import com.davils.konfetti.testing.testEventBus
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.fixture.configured
import com.davils.kostgres.core.internal.pool.PoolGauges
import com.davils.kostgres.core.telemetry.DatabaseEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val DATABASE: String = "orders"
private const val NODE: String = "primary"
private const val OPERATION: String = "billing"
private const val REPLICA: String = "replica-1"
private const val LAG_BYTES: Long = 42

private const val POINTS: Int = 4

private const val SELECT: String = "select"

private fun MeterRegistry.pointsOf(name: String): Int {
    val families = snapshot().families
    return families.single { family -> family.descriptor.name.value == name }.points.size
}

@OptIn(ExperimentalCoroutinesApi::class)
class TelemetryTest : FunSpec({
    context("the telemetry of a database") {
        test("registers every meter and publishes every event") {
            runTest {
                val registry = meterRegistry()
                val bus = testEventBus(backgroundScope)
                val topic = bus.declare(DatabaseEvent.TOPIC).getOrThrow()
                val seen = mutableListOf<DatabaseEvent>()
                backgroundScope.launch { topic.events().collect { envelope -> seen += envelope.payload } }
                runCurrent()
                val configuration = configured {
                    telemetry {
                        meters = registry
                        events = bus
                        slowTransaction = 1.milliseconds
                        isStatementTraced = true
                    }
                }
                val telemetry = Telemetry(DATABASE, configuration.telemetry, "db.internal:5432")
                val broken = DatabaseFailure.Connection(Phase.Commit)
                telemetry.pools(mapOf(NODE to PoolGauges(inUse = 1, waiting = 0, open = 2, idle = 1)))
                telemetry.lag(REPLICA, lag = LAG_BYTES, delay = 2.seconds)
                telemetry.finished(operation = OPERATION, isReadOnly = false, failure = null, duration = 1.seconds)
                telemetry.finished(operation = OPERATION, isReadOnly = true, failure = broken, duration = 0.seconds)
                telemetry.retried()
                telemetry.waited(NODE, 3.milliseconds)
                telemetry.opened(node = NODE, duration = 5.milliseconds, version = "18.6")
                telemetry.unopened(node = NODE, duration = 5.milliseconds, failure = broken)
                telemetry.discarded(NODE, null)
                telemetry.fellBack()
                telemetry.rotated(isRefused = true)
                telemetry.tlsRotated()
                telemetry.replica(REPLICA, isServing = false)
                telemetry.leadership("42", isLeading = true)
                telemetry.closed()
                runCurrent()

                val names = registry.snapshot().families.map { family -> family.descriptor.name.value }
                names shouldContainAll listOf(
                    Meters.TRANSACTIONS,
                    Meters.DURATION,
                    Meters.RETRIES,
                    Meters.SLOW,
                    Meters.DISCARDED,
                    Meters.BORROW_WAIT,
                    Meters.CONNECT,
                    Meters.FALLBACKS,
                    Meters.ROTATIONS,
                    Meters.POOL,
                    Meters.LAG,
                    Meters.DELAY,
                )
                seen.map { event -> event::class.simpleName } shouldContainAll listOf(
                    "SlowTransaction",
                    "Connected",
                    "ConnectFailed",
                    "ConnectionDiscarded",
                    "CredentialsRotated",
                    "TlsRotated",
                    "ReplicaChanged",
                    "LeadershipChanged",
                    "Closed",
                )
            }
        }

        test("shows the pools of every database of a registry until each of them is closed") {
            val registry = meterRegistry()
            val described = configured { telemetry { meters = registry } }.telemetry
            val databases = listOf("orders", "reports").map { name -> Telemetry(name, described, "db") }
            val pool = PoolGauges(inUse = 1, waiting = 0, open = 2, idle = 1)
            databases.forEach { telemetry ->
                telemetry.pools(mapOf(NODE to pool))
                telemetry.lag(REPLICA, lag = LAG_BYTES, delay = 2.seconds)
            }
            registry.pointsOf(Meters.POOL) shouldBe POINTS * 2
            registry.pointsOf(Meters.LAG) shouldBe 2
            databases.first().forgotten(listOf(NODE, REPLICA))
            registry.pointsOf(Meters.POOL) shouldBe POINTS
            registry.pointsOf(Meters.DELAY) shouldBe 1
        }

        test("traces a statement only when asked and ends a failed span as an error") {
            val quiet = Telemetry(DATABASE, configured().telemetry, "db.internal:5432")
            val traced = Telemetry(DATABASE, configured { telemetry { isStatementTraced = true } }.telemetry, "db")

            quiet.statement(SELECT) shouldBe null
            quiet.isStatementTraced shouldBe false
            traced.isStatementTraced shouldBe true
            val span = quiet.transaction(operation = OPERATION, isReadOnly = true)
            quiet.ended(span, DatabaseFailure.Closed)
            quiet.ended(quiet.transaction(operation = OPERATION, isReadOnly = false), null)
            SpanOutcome.Error.name shouldBe "Error"
        }
    }

    context("a telemetry without meters") {
        test("traces statements only when asked and counts nothing") {
            val quiet = Telemetry(
                DATABASE,
                configured { telemetry { slowTransaction = 1.milliseconds } }.telemetry,
                "db",
            )
            quiet.statement(SELECT) shouldBe null
            quiet.finished(operation = OPERATION, isReadOnly = false, failure = null, duration = 1.seconds)
            quiet.rotated(isRefused = false)
            quiet.pools(emptyMap())
            quiet.lag(REPLICA, lag = null, delay = null)
            quiet.forgotten(listOf(REPLICA))
            val traced = Telemetry(DATABASE, configured { telemetry { isStatementTraced = true } }.telemetry, "db")
            traced.statement(SELECT) shouldNotBe null
            val counted = Telemetry(DATABASE, configured { telemetry { meters = meterRegistry() } }.telemetry, "db")
            val rejected = DatabaseFailure.Rejected(RejectionKind.Saturated)
            counted.finished(operation = OPERATION, isReadOnly = false, failure = rejected, duration = 1.seconds)
            counted.lag(REPLICA, lag = null, delay = null)
        }
    }
})
