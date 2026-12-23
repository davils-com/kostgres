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

import com.davils.knot.failure.failures
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.postgres
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val REFUSED: Int = 3
private val CHANNEL: Identifier = Identifier("orders")
private val SETTLED: Duration = 10.seconds

private fun unreachable(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    configure: DatabaseBuilder.() -> Unit = {},
): Database = postgres(scope, dispatcher) {
    applicationName = "unit"
    endpoint {
        host = "127.0.0.1"
        port = Port(1)
        database = "orders"
    }
    tls { isDisabled = true }
    isPlaintextPasswordAllowed = true
    credentials("app", SecretText.of("secret"))
    configure()
}

private fun Notifier.subscription(): Flow<Notification> =
    listen(setOf(CHANNEL)).shouldBeInstanceOf<Outcome.Success<Flow<Notification>>>().value

class ListenerTest : FunSpec({
    context("a listener without a server") {
        test("keeps trying while somebody listens and rests once nobody does") {
            val scope = CoroutineScope(Job())
            val database = unreachable(scope)
            val notifier = database.notifier(scope) {
                retry = 50.milliseconds
                maxRetry = 100.milliseconds
            }
            try {
                val listening = scope.launch { notifier.subscription().collect {} }
                withTimeout(SETTLED) { notifier.state.first { state -> state == NotifierState.Reconnecting } }
                listening.cancel()
                withTimeout(SETTLED) { notifier.state.first { state -> state == NotifierState.Idle } }
            } finally {
                notifier.close()
                database.close()
                scope.cancel()
            }
        }

        test("survives a provider of credentials that throws and hands its failure over once") {
            val scope = CoroutineScope(Job())
            val handler = failures(scope)
            val database = unreachable(scope) {
                credentials = CredentialsProvider { error("the vault is sealed") }
                failures = handler
            }
            val notifier = database.notifier(scope) {
                retry = 10.milliseconds
                maxRetry = 10.milliseconds
            }
            try {
                scope.launch { notifier.subscription().collect {} }
                withTimeout(SETTLED) { notifier.state.first { state -> state == NotifierState.Reconnecting } }
                delay(100.milliseconds)
                notifier.state.value shouldBe NotifierState.Reconnecting
                handler.metrics().reported shouldBe 1
                scope.isActive shouldBe true
            } finally {
                notifier.close()
                database.close()
                scope.cancel()
            }
        }

        test("ends a subscription that starts after the notifier was closed") {
            val scope = CoroutineScope(Job())
            val database = unreachable(scope)
            val notifier = database.notifier(scope)
            try {
                val late = notifier.subscription()
                notifier.close()
                withTimeout(SETTLED) { late.toList() } shouldBe emptyList()
            } finally {
                database.close()
                scope.cancel()
            }
        }
    }

    context("notifications and their description") {
        test("are equal by their parts and refuse every option outside its rules") {
            Notification.Lagged(1).equals(Notification.Subscribed) shouldBe false
            Notification.Lagged(2).toString() shouldBe "Lagged(missed=2)"
            val message = Notification.Message(channel = CHANNEL, payload = "p", origin = 1)
            message shouldNotBe Notification.Message(channel = Identifier("other"), payload = "p", origin = 1)
            message shouldNotBe Notification.Message(channel = CHANNEL, payload = "p", origin = 2)
            message.equals(Notification.Subscribed) shouldBe false
            val builder = NotifierBuilder()
            builder.bufferCapacity = 0
            builder.pollInterval = Duration.INFINITE
            builder.retry = 2.seconds
            builder.maxRetry = 1.seconds
            builder.validate().violations shouldHaveSize REFUSED
        }
    }
})
