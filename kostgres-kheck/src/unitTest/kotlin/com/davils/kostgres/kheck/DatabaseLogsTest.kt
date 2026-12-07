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

package com.davils.kostgres.kheck

import com.davils.konfetti.core.consume.Consumption
import com.davils.konfetti.testing.testEventBus
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.record.LogValue
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.SqlState
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.telemetry.DatabaseEvent
import com.davils.kostgres.kheck.fixture.RecordingLogger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val ORDERS: String = "orders"
private const val PRIMARY: String = "primary"
private const val REPLICA: String = "replica-1"
private const val CLOSED: String = "closed the database"
private const val REASON: String = "reason"
private const val SERVER: String = "Server"

private fun RecordingLogger.logged(event: DatabaseEvent): String {
    clear()
    log(event)
    val entry = entries.single()
    return "${entry.level} ${entry.logger.value}: ${entry.event.message}"
}

class DatabaseLogsTest : FunSpec({
    context("an event of a database") {
        test("is logged at the level an operator acts on") {
            val logger = RecordingLogger(LoggerName("kostgres"))
            val transient = DatabaseFailure.Connection(phase = Phase.Connect)
            val refusal = DatabaseFailure.Unsupported(UnsupportedReason.PrivilegedRole)

            logger.logged(DatabaseEvent.Connected(database = ORDERS, node = PRIMARY, serverVersion = "18.1")) shouldBe
                "Info kostgres: connected to the database"
            logger.logged(DatabaseEvent.ConnectFailed(database = ORDERS, node = PRIMARY, failure = transient)) shouldBe
                "Debug kostgres: could not connect to the database"
            logger.logged(DatabaseEvent.ConnectFailed(database = ORDERS, node = PRIMARY, failure = refusal)) shouldBe
                "Warn kostgres: the database refused the connection for good"
            logger.logged(DatabaseEvent.ConnectionDiscarded(database = ORDERS, node = PRIMARY, failure = null)) shouldBe
                "Warn kostgres.pool: gave up a connection to the database"
            logger.logged(
                DatabaseEvent.CredentialsRotated(database = ORDERS, isRefused = false),
            ) shouldBe "Info kostgres: rotated the credentials of the database"
            logger.logged(
                DatabaseEvent.CredentialsRotated(database = ORDERS, isRefused = true),
            ) shouldBe "Warn kostgres: rotated the credentials of the database"
            logger.logged(DatabaseEvent.ReplicaChanged(database = ORDERS, node = REPLICA, isServing = true)) shouldBe
                "Info kostgres.node: a replica serves reads"
            logger.logged(DatabaseEvent.ReplicaChanged(database = ORDERS, node = REPLICA, isServing = false)) shouldBe
                "Warn kostgres.node: a replica serves no reads any more"
            logger.logged(
                DatabaseEvent.LeadershipChanged(database = ORDERS, election = "jobs", isLeading = true),
            ) shouldBe
                "Info kostgres.leadership: gained the leadership"
            logger.logged(
                DatabaseEvent.LeadershipChanged(database = ORDERS, election = "jobs", isLeading = false),
            ) shouldBe
                "Info kostgres.leadership: lost the leadership"
            logger.logged(
                DatabaseEvent.SlowTransaction(database = ORDERS, operation = "checkout", duration = 2.seconds),
            ) shouldBe
                "Warn kostgres.transaction: a transaction took longer than its threshold"
            logger.logged(
                DatabaseEvent.TlsRotated(ORDERS),
            ) shouldBe "Info kostgres: rotated the TLS material of the database"
            logger.logged(DatabaseEvent.Closed(ORDERS)) shouldBe "Info kostgres: $CLOSED"
        }

        test("names its failure by kind, classification and SQLSTATE only") {
            val logger = RecordingLogger()
            val failure = DatabaseFailure.Server(
                state = SqlState("28P01"),
                diagnostic = "password authentication failed",
            )
            logger.log(DatabaseEvent.ConnectFailed(database = ORDERS, node = PRIMARY, failure = failure))
            logger.log(DatabaseEvent.ConnectionDiscarded(database = ORDERS, node = PRIMARY, failure = failure))

            val fields = logger.events.first().fields
            fields["database"].shouldBeInstanceOf<LogValue.Text>().value shouldBe ORDERS
            fields[REASON].shouldBeInstanceOf<LogValue.Text>().value shouldBe SERVER
            fields["sqlstate"].shouldBeInstanceOf<LogValue.Text>().value shouldBe "28P01"
            val values = logger.events.flatMap { event -> event.fields.values }
            values.none { value -> "password" in value.toString() } shouldBe true
            logger.events
                .last()
                .fields[REASON]
                .shouldBeInstanceOf<LogValue.Text>()
                .value shouldBe SERVER
        }
    }

    context("the events on a bus") {
        test("reach the logger from the moment the consumer is attached") {
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val bus = testEventBus(scope)
                val logger = RecordingLogger()
                bus.logDatabaseEvents(logger, owner = scope).shouldBeInstanceOf<Consumption.Attached>()
                bus.logDatabaseEvents(logger).shouldBeInstanceOf<Consumption.Duplicate>()
                bus[DatabaseEvent.TOPIC].publish(DatabaseEvent.Closed(ORDERS))
                withTimeout(5.seconds) {
                    while (logger.entries.isEmpty()) delay(10.milliseconds)
                }
                logger.messages shouldBe listOf(CLOSED)
            } finally {
                scope.cancel()
            }
        }
    }
})
