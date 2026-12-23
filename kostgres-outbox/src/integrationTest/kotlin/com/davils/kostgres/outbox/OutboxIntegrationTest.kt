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

package com.davils.kostgres.outbox

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.record.LogValue
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Roles
import com.davils.kostgres.fixture.server.Servers
import com.davils.kostgres.testing.logging.RecordingLogger
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val SETTLED = 30.seconds
private val schemaOwner: Credentials = Credentials.Password(Roles.OWNER, SecretText.of(Roles.PASSWORD))
private val application: Identifier = Identifier(Roles.APPLICATION)

private fun OutboxBuilder.quick() {
    pollInterval = 20.milliseconds
    retry = 20.milliseconds
    maxRetry = 50.milliseconds
}

private suspend fun migrated(outbox: Outbox) {
    val migrator = outbox.migrator(grantee = application) { owner = schemaOwner }
    migrator.migrate().shouldBeInstanceOf<Outcome.Success<*>>()
}

private fun messageOf(payload: String, key: String = FIRST): OutboxMessage =
    OutboxMessage(topic = TOPIC, key = key, payload = payload.encodeToByteArray())

private suspend fun Outbox.enqueued(database: Database, payload: String, key: String = FIRST) {
    val message = messageOf(payload = payload, key = key)
    database.transaction { enqueue(this, message).bind() }.shouldBeInstanceOf<Outcome.Success<*>>()
}

private suspend fun awaited(condition: suspend () -> Boolean) {
    withTimeout(SETTLED) {
        while (!condition()) delay(20.milliseconds)
    }
}

private suspend fun buried(outbox: Outbox): List<DeadLetter> {
    val read = outbox.deadLetters()
    return read.getOrNull().orEmpty()
}

private fun Delivery.text(): String = message.payload.decodeToString()

private fun MeterRegistry.total(name: String): Double {
    val family = snapshot().families.single { candidate -> candidate.descriptor.name.value == name }
    return family.points.filterIsInstance<SumPoint>().sumOf { point -> point.value }
}

class OutboxIntegrationTest : FunSpec({
    val server = Servers.secured

    test("publishes a committed message, never a rolled back one, and records it in the inbox once") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val outbox = database.outbox { quick() }
            migrated(outbox)
            shouldThrow<IllegalStateException> {
                database.transaction {
                    outbox.enqueue(this, messageOf(payload = "rolled back")).bind()
                    error("roll back")
                }
            }
            outbox.enqueued(database = database, payload = "committed")
            val published = ConcurrentLinkedQueue<Delivery>()
            val relay = outbox.relay(scope) { delivery -> published += delivery }
            awaited { published.isNotEmpty() }
            relay.stop(SETTLED) shouldBe true
            relay.state.value shouldBe RelayState.Closed

            val delivery = published.single()
            delivery.text() shouldBe "committed"
            delivery.attempt shouldBe 1
            delivery.toString() shouldBe "Delivery(id=${delivery.id}, topic=orders, attempt=1)"
            val inbox = outbox.inbox("billing")
            database.transaction { inbox.once(this, delivery.id).bind() } shouldBe Outcome.Success(true)
            database.transaction { inbox.once(this, delivery.id).bind() } shouldBe Outcome.Success(false)
            outbox.inbox("shipping").let { other ->
                database.transaction { other.once(this, delivery.id).bind() } shouldBe Outcome.Success(true)
            }
            inbox.prune(delivery.createdAt) shouldBe Outcome.Success(0L)
            inbox.prune(Clock.System.now() + 1.seconds) shouldBe Outcome.Success(1L)
            val left = statement("select count(*) as n from kostgres_outbox.outbox_message") {}
            database.read { single(left) { row -> row["n", SqlType.Int8] }.bind() } shouldBe Outcome.Success(0L)
        } finally {
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("shares the work between two relays and keeps the order of every key") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val outbox = database.outbox {
                quick()
                batchSize = 3
            }
            migrated(outbox)
            val keys = listOf("a", "b", "c", "d")
            repeat(KEYED) { index ->
                keys.forEach { key -> outbox.enqueued(database = database, payload = "$key-$index", key = key) }
            }
            val published = ConcurrentLinkedQueue<Delivery>()
            val first = outbox.relay(scope) { delivery ->
                delay(2.milliseconds)
                published += delivery
            }
            val second = outbox.relay(scope) { delivery -> published += delivery }
            awaited { published.size >= KEYED * keys.size }
            first.stop(SETTLED)
            second.stop(SETTLED)

            published shouldHaveSize KEYED * keys.size
            keys.forEach { key ->
                val order = published.filter { delivery -> delivery.message.key == key }.map { it.text() }
                order shouldContainExactly List(KEYED) { index -> "$key-$index" }
            }
        } finally {
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("keeps a later writer of the same key behind an earlier transaction that is still open") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val outbox = database.outbox { quick() }
            migrated(outbox)
            val published = ConcurrentLinkedQueue<String>()
            val relay = outbox.relay(scope) { delivery -> published += delivery.text() }
            val written = CompletableDeferred<Unit>()
            val earlier = async {
                database.transaction {
                    outbox.enqueue(this, messageOf(payload = "earlier")).bind()
                    written.complete(Unit)
                    delay(HELD)
                }
            }
            written.await()
            val later = async { outbox.enqueued(database = database, payload = "later") }
            delay(HELD / 2)
            published.toList() shouldBe emptyList()
            earlier.await()
            later.await()
            awaited { published.size == 2 }
            relay.stop(SETTLED)
            published.toList() shouldContainExactly listOf("earlier", "later")
        } finally {
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("buries a message after its last attempt, lets its key go on and requeues it") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val registry = meterRegistry()
        val recording = RecordingLogger()
        val database = TestDatabases.secured(this, server, name) {
            telemetry { meters = registry }
            logger = recording
        }
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val outbox = database.outbox {
                quick()
                maxAttempts = 2
            }
            migrated(outbox)
            outbox.enqueued(database = database, payload = POISON)
            outbox.enqueued(database = database, payload = AFTER)
            val published = ConcurrentLinkedQueue<String>()
            val attempts = ConcurrentLinkedQueue<Int>()
            val isPoisoned = AtomicBoolean(true)
            val relay = outbox.relay(scope) { delivery ->
                if (delivery.text() == POISON) attempts += delivery.attempt
                check(!(isPoisoned.get() && delivery.text() == POISON)) { "poisoned" }
                published += delivery.text()
            }
            awaited { published.contains(AFTER) }
            attempts.toList() shouldContainExactly listOf(1, 2)
            val buried = checkNotNull(outbox.deadLetters().getOrNull()).single()
            buried.message.payload.decodeToString() shouldBe POISON
            buried.attempts shouldBe 2
            buried.error shouldBe "java.lang.IllegalStateException"
            buried.toString() shouldBe "DeadLetter(id=${buried.id}, topic=orders, attempts=2, " +
                "error=java.lang.IllegalStateException)"

            awaited { recording.records.any { record -> record.logger.value == RELAY_LOGGER } }
            val logged = recording.records.single { record -> record.logger.value == RELAY_LOGGER }
            logged.level shouldBe LogLevel.Warn
            logged.fields["id"] shouldBe LogValue.Text(buried.id.toString())
            logged.fields["error"] shouldBe LogValue.Text("java.lang.IllegalStateException")
            logged.toString() shouldNotContain "poisoned"

            isPoisoned.set(false)
            outbox.requeue(buried.id) shouldBe Outcome.Success(true)
            outbox.requeue(buried.id) shouldBe Outcome.Success(false)
            awaited { published.contains(POISON) }
            relay.stop(SETTLED)
            outbox.deadLetters() shouldBe Outcome.Success(emptyList())
            registry.total(OUTBOX_PUBLISHED) shouldBe 2.0
            registry.total(OUTBOX_FAILED) shouldBe 2.0
            registry.total(OUTBOX_DEAD_LETTERED) shouldBe 1.0
        } finally {
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("waits for its tables, then relays, and names an error of a class without a name") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val recording = RecordingLogger()
        val database = TestDatabases.secured(this, server, name) { logger = recording }
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val outbox = database.outbox {
                quick()
                maxAttempts = 1
            }
            val relay = outbox.relay(scope) { throw object : IllegalStateException() {} }
            withTimeout(SETTLED) { relay.state.first { state -> state == RelayState.Failing } }
            migrated(outbox)
            outbox.enqueued(database = database, payload = POISON)
            withTimeout(SETTLED) { relay.state.first { state -> state == RelayState.Relaying } }
            awaited { buried(outbox).isNotEmpty() }
            relay.stop(SETTLED) shouldBe true
            buried(outbox).single().error shouldBe "unknown"
            val logged = recording.records.filter { record -> record.logger.value == RELAY_LOGGER }
            logged.map { record -> record.message } shouldContainExactly listOf(
                "the relay cannot claim messages and tries again",
                "the relay claims messages again",
                "the relay gave up a message, which is a dead letter now",
            )
        } finally {
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("refuses rows in the database that the outbox could not read back") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        try {
            val outbox = database.outbox { quick() }
            migrated(outbox)
            val inserts = listOf(
                "insert into kostgres_outbox.outbox_message (topic, key, payload) values (:topic, 'k', '\\x00')",
                "insert into kostgres_outbox.outbox_dead_letter " +
                    "(id, topic, key, payload, created_at, attempts, error) " +
                    "values (uuidv7(), :topic, 'k', '\\x00', now(), 0, 'e')",
            )
            val emoji = "\uD83D\uDE00"
            for (sql in inserts) {
                listOf("a\u0001", "a\u0085", emoji.repeat(LONGEST_TEXT + 1)).forEach { topic ->
                    val refused = statement(sql) { text(name = "topic", value = topic) }
                    val outcome = database.transaction(options = { isRetried = false }) { execute(refused).bind() }
                    val failure = outcome.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
                    failure.shouldBeInstanceOf<DatabaseFailure.Server>().condition shouldBe Condition.CheckViolation
                }
                val accepted = statement(sql) { text(name = "topic", value = emoji.repeat(LONGEST_TEXT)) }
                database.transaction { execute(accepted).bind() } shouldBe Outcome.Success(1L)
            }
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("tries a publisher that outlasts its timeout again") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val outbox = database.outbox {
                quick()
                publishTimeout = 100.milliseconds
            }
            migrated(outbox)
            outbox.enqueued(database = database, payload = "slow")
            val attempts = ConcurrentLinkedQueue<Int>()
            val retried = CompletableDeferred<Unit>()
            val relay = outbox.relay(scope) { delivery ->
                attempts += delivery.attempt
                if (delivery.attempt > 1) retried.complete(Unit)
                delay(10.seconds)
            }
            withTimeout(SETTLED) { retried.await() }
            relay.stop(1.milliseconds) shouldBe false
            relay.state.value shouldBe RelayState.Closed
            attempts.take(2) shouldContainExactly listOf(1, 2)
        } finally {
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }
})

private const val RELAY_LOGGER: String = "kostgres.outbox"
private const val KEYED: Int = 15
private const val LONGEST_TEXT: Int = 200
private const val OUTBOX_PUBLISHED: String = "kostgres.outbox.published"
private const val OUTBOX_FAILED: String = "kostgres.outbox.failed"
private const val OUTBOX_DEAD_LETTERED: String = "kostgres.outbox.dead_lettered"
private const val TOPIC: String = "orders"
private const val FIRST: String = "1"
private const val POISON: String = "poison"
private const val AFTER: String = "after"
private val HELD = 600.milliseconds
