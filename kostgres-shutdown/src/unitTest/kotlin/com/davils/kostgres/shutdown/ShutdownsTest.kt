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

package com.davils.kostgres.shutdown

import com.davils.knot.shutdown.ShutdownPhase
import com.davils.knot.shutdown.report.TaskReport
import com.davils.knot.shutdown.shutdown
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.postgres
import com.davils.kostgres.notification.NotifierState
import com.davils.kostgres.notification.notifier
import com.davils.kostgres.outbox.RelayState
import com.davils.kostgres.outbox.outbox
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

private fun database(scope: CoroutineScope, dispatcher: CoroutineDispatcher = Dispatchers.IO): Database =
    postgres(scope, dispatcher) {
        applicationName = "unit"
        endpoint { database = "orders" }
        tls { isDisabled = true }
        isPlaintextPasswordAllowed = true
        credentials("app", SecretText.of("secret"))
    }

private fun TaskReport.named(): Pair<String, ShutdownPhase> = name.value to phase

class ShutdownsTest : FunSpec({
    context("the shutdown of a database") {
        test("drains it and closes it after the components stopped") {
            val database = database(this)
            val relay = database.outbox().relay(this) { error("never published") }
            val notifier = database.notifier(this)
            val shutdown = shutdown(this) {
                postgres(database)
                relay(relay)
                notifier(notifier)
            }

            val report = shutdown.initiate()

            report.isClean shouldBe true
            report.tasks.map { task -> task.named() } shouldBe listOf(
                "outbox-relay" to ShutdownPhase.Stop,
                "postgres-notifier" to ShutdownPhase.Stop,
                "postgres-drain" to ShutdownPhase.Release,
                "postgres-close" to ShutdownPhase.Release,
            )
            relay.state.value shouldBe RelayState.Closed
            notifier.state.value shouldBe NotifierState.Closed
            database.connect() shouldBe Outcome.Failure(DatabaseFailure.Closed)
        }

        test("takes the names it is given") {
            val database = database(this)
            val shutdown = shutdown(this) { postgres(database, name = "orders") }

            val report = shutdown.initiate()

            report.tasks.map { task -> task.name.value } shouldBe listOf("orders-drain", "orders-close")
        }
    }
})
