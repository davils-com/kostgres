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

package com.davils.kostgres.outbox.internal

import com.davils.knot.failure.failures
import com.davils.kore.kheck.record.LogValue
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.postgres
import com.davils.kostgres.outbox.RelayState
import com.davils.kostgres.outbox.outbox
import com.davils.kostgres.testing.logging.RecordingLogger
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val RELAY: LogValue = LogValue.Text("outbox-relay")

private fun database(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    configure: DatabaseBuilder.() -> Unit,
): Database = postgres(scope, dispatcher) {
    applicationName = "unit"
    endpoint { database = "orders" }
    tls { isDisabled = true }
    isPlaintextPasswordAllowed = true
    credentials("app", SecretText.of("secret"))
    configure()
}

class RelayLoopTest : FunSpec({
    context("a relay whose round fails unexpectedly") {
        test("keeps trying and hands the failure over once") {
            val scope = CoroutineScope(Job())
            val handler = failures(scope)
            val time = BrokenTimeSource()
            val recording = RecordingLogger()
            val database = database(scope) {
                telemetry { timeSource = time }
                logger = recording
                failures = handler
            }
            try {
                time.isBroken = true
                val outbox = database.outbox {
                    retry = 10.milliseconds
                    maxRetry = 10.milliseconds
                }
                val relay = outbox.relay(scope) { error("never published") }
                withTimeout(5.seconds) { relay.state.first { state -> state == RelayState.Failing } }
                delay(100.milliseconds)

                relay.state.value shouldBe RelayState.Failing
                val reported = recording.records.filter { record -> record.fields["loop"] == RELAY }
                reported.size shouldBe 1
                handler.metrics().reported shouldBeGreaterThanOrEqual 1L
                scope.isActive shouldBe true
                relay.stop(1.seconds) shouldBe true
            } finally {
                time.isBroken = false
                database.close()
                scope.cancel()
            }
        }
    }
})
