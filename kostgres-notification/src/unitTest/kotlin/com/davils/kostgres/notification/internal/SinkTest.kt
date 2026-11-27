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

package com.davils.kostgres.notification.internal

import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.notification.Notification
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val ORDERS: Identifier = Identifier("orders")
private val message: Notification = Notification.Message(channel = ORDERS, payload = "p", origin = 1)

class SinkTest : FunSpec({
    context("a sink") {
        test("greets a subscription once and as reconnected afterwards") {
            val sink = Sink(setOf(ORDERS), capacity = 2)

            sink.attach() shouldBe Notification.Subscribed
            sink.attach() shouldBe Notification.Reconnected
        }

        test("drops what does not fit and reports how much it dropped once there is room") {
            val sink = Sink(setOf(ORDERS), capacity = 1)
            sink.offer(message) shouldBe true
            sink.offer(message) shouldBe false
            sink.offer(message) shouldBe false
            sink.channel.tryReceive().getOrNull() shouldBe message
            sink.flush()

            sink.channel.tryReceive().getOrNull() shouldBe Notification.Lagged(2)
        }
    }

    context("a registry") {
        test("knows every channel of its sinks and forgets a sink that left") {
            val registry = Registry()
            val first = Sink(setOf(ORDERS), capacity = 1)
            val second = Sink(setOf(Identifier("payments")), capacity = 1)
            registry.register(first)
            registry.register(second)

            registry.channels shouldBe setOf(ORDERS, Identifier("payments"))
            registry.unregister(first)
            registry.sinks shouldBe listOf(second)
            registry.clear() shouldBe listOf(second)
            registry.sinks shouldBe emptyList()
        }
    }
})
