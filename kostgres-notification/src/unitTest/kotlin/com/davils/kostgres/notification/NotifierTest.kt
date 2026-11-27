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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.postgres
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val ORDERS: Identifier = Identifier("orders")
private const val LARGE_BUFFER: Int = 70_000
private const val REFUSED: Int = 3
private const val SECRET: String = "secret"
private val MAX_RETRY: Duration = Duration.parse("1s")

class NotifierTest : FunSpec({
    context("a notifier behind a pooler in transaction mode") {
        test("refuses to listen, since the pooler keeps no session") {
            val database = postgres(this, StandardTestDispatcher()) {
                applicationName = "unit"
                endpoint { database = "orders" }
                tls { isDisabled = true }
                isPlaintextPasswordAllowed = true
                credentials("app", SecretText.of(SECRET))
                profile = Profile.TransactionPooler
                connection { prepareThreshold = 0 }
            }
            val notifier = database.notifier(this)
            try {
                notifier.listen(setOf(ORDERS)) shouldBe
                    Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.TransactionPooler))
                shouldThrow<IllegalArgumentException> { notifier.listen(emptySet()) }
                notifier.toString() shouldNotContain SECRET
            } finally {
                notifier.close()
                notifier.close()
                database.close()
            }
        }
    }

    context("the description of a notifier") {
        test("refuses a buffer, a poll interval and a retry outside their rules") {
            val builder = NotifierBuilder()
            builder.bufferCapacity = LARGE_BUFFER
            builder.pollInterval = 1.milliseconds
            builder.retry = Duration.ZERO

            builder.validate().violations.size shouldBe REFUSED
            shouldThrow<ValidationException> { builder.build() }
        }

        test("keeps every option it was given") {
            val builder = NotifierBuilder()
            builder.bufferCapacity = 1
            builder.maxRetry = MAX_RETRY
            val configuration = builder.build()

            configuration.bufferCapacity shouldBe 1
            configuration.toString() shouldNotContain SECRET
        }
    }

    context("the notifications") {
        test("are equal by their parts") {
            Notification.Lagged(1) shouldBe Notification.Lagged(1)
            Notification.Lagged(1).hashCode() shouldBe Notification.Lagged(1).hashCode()
            (Notification.Lagged(1) == Notification.Lagged(2)) shouldBe false
            val message = Notification.Message(channel = ORDERS, payload = "p", origin = 1)
            message shouldBe Notification.Message(channel = ORDERS, payload = "p", origin = 1)
            message.hashCode() shouldBe Notification.Message(channel = ORDERS, payload = "p", origin = 1).hashCode()
            (message == Notification.Message(channel = ORDERS, payload = "q", origin = 1)) shouldBe false
            message.toString() shouldNotContain "payload"
        }
    }
})
