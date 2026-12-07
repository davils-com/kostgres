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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.postgres
import com.davils.kostgres.outbox.internal.schemaOf
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val SECRET: String = "secret"
private const val REFUSED: Int = 7
private const val LONGEST: Int = 200
private const val LARGEST: Int = 1024 * 1024
private const val TOPIC: String = "orders"
private const val CONSUMER: String = "billing"
private const val CHANGED: Byte = 9
private const val TOO_MANY_ATTEMPTS: Int = 10_001
private const val LARGEST_BATCH: Int = 1_000
private val APP: Identifier = Identifier("kostgres_app")
private val EVENTS: Identifier = Identifier("events")
private val SHORTEST_POLL: Duration = 10.milliseconds

private fun database(scope: CoroutineScope): Database = postgres(scope, StandardTestDispatcher()) {
    applicationName = "unit"
    endpoint { database = TOPIC }
    tls { isDisabled = true }
    isPlaintextPasswordAllowed = true
    credentials("app", SecretText.of(SECRET))
}

class OutboxTest : FunSpec({
    context("a message") {
        test("takes a topic and a key up to their longest and a payload up to its largest") {
            val message = OutboxMessage(
                topic = "t".repeat(LONGEST),
                key = "k".repeat(LONGEST),
                payload = ByteArray(LARGEST),
            )
            message.payload.size shouldBe LARGEST
        }

        test("counts its texts in code points, as the database does") {
            val emoji = "\uD83D\uDE00"
            val longest = OutboxMessage(topic = emoji.repeat(LONGEST), key = "k", payload = ByteArray(0))
            longest.topic.length shouldBe LONGEST * 2
            shouldThrow<IllegalArgumentException> {
                OutboxMessage(topic = emoji.repeat(LONGEST + 1), key = "k", payload = ByteArray(0))
            }
            shouldThrow<IllegalArgumentException> {
                OutboxMessage(topic = "t\u0085", key = "k", payload = ByteArray(0))
            }
        }

        test("refuses an empty, a too long or a controlled text and a too large payload") {
            shouldThrow<IllegalArgumentException> { OutboxMessage(topic = "", key = "k", payload = ByteArray(0)) }
            shouldThrow<IllegalArgumentException> {
                OutboxMessage(topic = "t".repeat(LONGEST + 1), key = "k", payload = ByteArray(0))
            }
            shouldThrow<IllegalArgumentException> { OutboxMessage(topic = "t", key = "k\n", payload = ByteArray(0)) }
            shouldThrow<IllegalArgumentException> {
                OutboxMessage(topic = "t", key = "k", payload = ByteArray(LARGEST + 1))
            }
        }

        test("keeps its payload to itself and is equal by its parts") {
            val payload = byteArrayOf(1, 2)
            val message = OutboxMessage(topic = TOPIC, key = "1", payload = payload)
            payload[0] = CHANGED
            message.payload[0] = CHANGED
            message.payload[0] shouldBe 1.toByte()
            message shouldBe OutboxMessage(topic = TOPIC, key = "1", payload = byteArrayOf(1, 2))
            val same = OutboxMessage(topic = TOPIC, key = "1", payload = byteArrayOf(1, 2))
            message.hashCode() shouldBe same.hashCode()
            message shouldNotBe OutboxMessage(topic = TOPIC, key = "2", payload = byteArrayOf(1, 2))
            message shouldNotBe OutboxMessage(topic = "other", key = "1", payload = byteArrayOf(1, 2))
            message shouldNotBe OutboxMessage(topic = TOPIC, key = "1", payload = byteArrayOf(1))
            message.equals(TOPIC) shouldBe false
            message.toString() shouldBe "OutboxMessage(topic=orders, size=2)"
        }
    }

    context("the description of an outbox") {
        test("refuses every option outside its rules") {
            val builder = OutboxBuilder()
            builder.batchSize = 0
            builder.maxAttempts = TOO_MANY_ATTEMPTS
            builder.pollInterval = 1.milliseconds
            builder.publishTimeout = 2.hours
            builder.lease = 2.hours
            builder.retry = Duration.ZERO
            builder.maxRetry = Duration.INFINITE

            builder.validate().violations shouldHaveSize REFUSED
            shouldThrow<ValidationException> { builder.build() }
        }

        test("refuses a batch past its largest and no attempt at all") {
            val builder = OutboxBuilder()
            builder.batchSize = LARGEST_BATCH + 1
            builder.maxAttempts = 0

            builder.validate().violations shouldHaveSize 2
        }

        test("refuses a publish timeout as long as the lease and a retry past its longest") {
            val builder = OutboxBuilder()
            builder.publishTimeout = 1.seconds
            builder.lease = 1.seconds
            builder.retry = 2.seconds
            builder.maxRetry = 1.seconds

            builder.validate().violations shouldHaveSize 2
        }

        test("refuses an endless poll interval and a publish timeout of zero") {
            val builder = OutboxBuilder()
            builder.pollInterval = Duration.INFINITE
            builder.publishTimeout = Duration.ZERO

            builder.validate().violations shouldHaveSize 2
        }

        test("keeps every option it was given") {
            val builder = OutboxBuilder()
            builder.schema = EVENTS
            builder.batchSize = LARGEST_BATCH
            builder.maxAttempts = 1
            builder.pollInterval = SHORTEST_POLL
            builder.lease = 1.hours
            builder.publishTimeout = 1.seconds
            builder.retry = 1.seconds
            builder.maxRetry = 1.seconds
            val configuration = builder.build()

            configuration.schema shouldBe EVENTS
            configuration.batchSize shouldBe LARGEST_BATCH
            configuration.maxAttempts shouldBe 1
            configuration.pollInterval shouldBe SHORTEST_POLL
            configuration.lease shouldBe 1.hours
            configuration.publishTimeout shouldBe 1.seconds
            configuration.retry shouldBe 1.seconds
            configuration.maxRetry shouldBe 1.seconds
            configuration.toString() shouldBe "OutboxConfiguration(schema=events, batchSize=1000, lease=1h)"
            shouldThrow<IllegalStateException> { builder.batchSize = 2 }
        }
    }

    context("the schema") {
        test("creates the tables in the schema and grants only what the application needs") {
            val granted = schemaOf(schema = EVENTS, grantee = APP)
            granted shouldContain """create table "events".outbox_message"""
            granted shouldContain """grant usage on schema "events" to "kostgres_app""""
            granted shouldContain """grant select, insert, update, delete on "events".outbox_message"""
            granted shouldNotContain "grant all"
            schemaOf(schema = EVENTS, grantee = null) shouldNotContain "grant"
        }
    }

    context("an outbox") {
        test("refuses a consumer and a limit outside their rules and names itself") {
            val database = database(this)
            try {
                val outbox = database.outbox()
                shouldThrow<IllegalArgumentException> { outbox.inbox("") }
                shouldThrow<IllegalArgumentException> { outbox.inbox("c" + Char(0)) }
                shouldThrow<IllegalArgumentException> { outbox.deadLetters(limit = 0) }
                shouldThrow<IllegalArgumentException> { outbox.deadLetters(limit = 1_001) }
                outbox.inbox(CONSUMER).consumer shouldBe CONSUMER
                outbox.inbox(CONSUMER).toString() shouldBe "Inbox(consumer=billing)"
                outbox.toString() shouldBe "Outbox(schema=kostgres_outbox)"
                outbox.migrator().toString() shouldContain "Migrator"
                val plain = outbox.migrations().migrations()
                plain.single().version shouldBe "1"
                val granted = outbox.migrations(APP).migrations()
                granted.single().script shouldContain "kostgres_app"
            } finally {
                database.close()
            }
        }

        test("fails closed and stops its relay once the database is closed") {
            val database = database(this)
            val outbox = database.outbox()
            database.close()
            outbox.requeue(Uuid.random()) shouldBe Outcome.Failure(DatabaseFailure.Closed)
            outbox.deadLetters() shouldBe Outcome.Failure(DatabaseFailure.Closed)
            outbox.inbox(CONSUMER).prune(Clock.System.now()) shouldBe Outcome.Failure(DatabaseFailure.Closed)
            val relay = outbox.relay(this) { error("never published") }
            withTimeout(5.seconds) { relay.state.first { state -> state == RelayState.Closed } }
            relay.stop(1.seconds) shouldBe true
            relay.close()
            relay.toString() shouldBe "Relay(Closed)"
        }
    }
})
