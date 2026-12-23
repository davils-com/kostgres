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

package com.davils.kostgres.notification

import com.davils.kollect.core.meterRegistry
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Servers
import com.davils.kostgres.testing.logging.RecordingLogger
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val ORDERS: Identifier = Identifier("orders")
private val SETTLED = 20.seconds
private val SLOW = 200.milliseconds
private const val BURST: Int = 6

private fun Notifier.subscription(): Flow<Notification> = checkNotNull(listen(setOf(ORDERS)).getOrNull())

private suspend fun received(notifier: Notifier, count: Int): List<Notification> {
    val subscription = notifier.subscription()
    return subscription.take(count).toList()
}

class NotifierIntegrationTest : FunSpec({
    val server = Servers.secured

    test("delivers a notification once its transaction commits and never after a rollback") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        val scope = CoroutineScope(coroutineContext + Job())
        val notifier = database.notifier(scope) { pollInterval = 30.seconds }
        try {
            val received = async { withTimeout(SETTLED) { received(notifier, count = 2) } }
            withTimeout(SETTLED) { notifier.state.first { state -> state == NotifierState.Listening } }
            shouldThrow<IllegalStateException> {
                database.transaction {
                    notify(ORDERS, "rolled back").bind()
                    error("roll back")
                }
            }
            notifier.notify(ORDERS, "committed") shouldBe Outcome.Success(Unit)

            val messages = received.await()
            messages.first() shouldBe Notification.Subscribed
            messages[1].shouldBeInstanceOf<Notification.Message>().payload shouldBe "committed"
        } finally {
            notifier.close()
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("lets a second subscription listen at once and reconnects after the connection was killed") {
        val name = server.createDatabase()
        val reconnects = meterRegistry()
        val recording = RecordingLogger()
        val database = TestDatabases.secured(this, server, name) {
            telemetry { meters = reconnects }
            logger = recording
        }
        val scope = CoroutineScope(coroutineContext + Job())
        val notifier = database.notifier(scope) {
            pollInterval = 30.seconds
            retry = 1.seconds
        }
        try {
            val first = async { withTimeout(SETTLED) { received(notifier, count = 3) } }
            withTimeout(SETTLED) { notifier.state.first { state -> state == NotifierState.Listening } }
            val second = async { withTimeout(SETTLED) { received(notifier, count = 2) } }
            delay(1.seconds)
            notifier.notify(ORDERS, "both")
            second.await()[1].shouldBeInstanceOf<Notification.Message>().payload shouldBe "both"
            server.execute(
                "select pg_terminate_backend(pid) from pg_stat_activity where query like 'listen%' or " +
                    "wait_event = 'ClientRead' and datname = '$name' and backend_type = 'client backend'",
            )
            withTimeout(SETTLED) { first.await() }.last() shouldBe Notification.Reconnected
            val logged = recording.records.filter { record -> record.logger.value == "kostgres.notification" }
            logged.map { record -> record.message } shouldBe listOf(
                "the listener has no connection to the database and tries again",
                "the listener is connected to the database again",
            )
        } finally {
            notifier.close()
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("counts deliveries and drops, and listens again after it rested") {
        val name = server.createDatabase()
        val registry = meterRegistry()
        val database = TestDatabases.secured(this, server, name) { telemetry { meters = registry } }
        val scope = CoroutineScope(coroutineContext + Job())
        val notifier = database.notifier(scope) {
            pollInterval = 1.seconds
            bufferCapacity = 1
        }
        try {
            val lagged = async {
                withTimeout(SETTLED) {
                    val slow = notifier.subscription().onEach { delay(SLOW) }
                    slow.first { notification -> notification is Notification.Lagged }
                }
            }
            withTimeout(SETTLED) { notifier.state.first { state -> state == NotifierState.Listening } }
            repeat(BURST) { notifier.notify(ORDERS) }
            database.transaction { notify(ORDERS).bind() }
            lagged.await().shouldBeInstanceOf<Notification.Lagged>()
            withTimeout(SETTLED) { notifier.state.first { state -> state == NotifierState.Idle } }
            val again = async { withTimeout(SETTLED) { received(notifier, count = 2) } }
            withTimeout(SETTLED) { notifier.state.first { state -> state == NotifierState.Listening } }
            delay(1.seconds)
            notifier.notify(ORDERS, "again")
            again.await()[1].shouldBeInstanceOf<Notification.Message>().payload shouldBe "again"
            val names = registry.snapshot().families.map { family -> family.descriptor.name.value }
            names.contains("kostgres.notifications.dropped") shouldBe true
        } finally {
            notifier.close()
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("refuses a payload that is too large and a subscription after close") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        val notifier = database.notifier(this)
        try {
            val refused = notifier.notify(ORDERS, "x".repeat(8_000))
            refused
                .shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
                .failure
                .shouldBeInstanceOf<DatabaseFailure.Unsupported>()
            notifier.close()
            notifier.listen(setOf(ORDERS)) shouldBe Outcome.Failure(DatabaseFailure.Closed)
            notifier.state.value shouldBe NotifierState.Closed
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
