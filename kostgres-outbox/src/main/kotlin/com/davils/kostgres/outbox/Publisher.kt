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

/**
 * Publishes what the relay claimed, such as to a broker. A delivery counts as published when [publish] returns; when
 * it throws or outlasts the publish timeout of the outbox, the relay tries it again after a backoff, so a receiver
 * may see a message more than once and records it with [Inbox.once].
 *
 * @since 1.0.0
 */
public fun interface Publisher {
    /**
     * Publishes [delivery].
     *
     * @param delivery the delivery.
     * @throws Exception if the delivery could not be published.
     * @since 1.0.0
     */
    public suspend fun publish(delivery: Delivery)
}
