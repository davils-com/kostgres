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

import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A message the relay hands to its [Publisher], with what the receiver needs to process it once.
 *
 * @property id the identity of the message, the same on every attempt; a receiver records it with [Inbox.once].
 * @property message the message.
 * @property attempt which attempt this is, from 1.
 * @property createdAt when the message was written.
 * @since 1.0.0
 */
public class Delivery internal constructor(
    public val id: Uuid,
    public val message: OutboxMessage,
    public val attempt: Int,
    public val createdAt: Instant,
) {
    override fun toString(): String = "Delivery(id=$id, topic=${message.topic}, attempt=$attempt)"
}
