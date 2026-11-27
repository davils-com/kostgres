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

import com.davils.kostgres.outbox.internal.MAX_PAYLOAD_BYTES
import com.davils.kostgres.outbox.internal.MAX_TEXT_LENGTH
import com.davils.kostgres.outbox.internal.isText

/**
 * A message of the outbox: its topic, the key that orders it among the messages of the same topic and key, and its
 * payload.
 *
 * @property topic where the message goes, one to 200 characters, counted as Unicode code points, without control
 *   characters.
 * @property key the key, one to 200 code points without control characters; the messages of one topic and key are
 *   published in the order their transactions committed.
 * @param payload the body, at most 1 MiB.
 * @throws IllegalArgumentException if a part breaks its rule.
 * @since 1.0.0
 */
public class OutboxMessage(public val topic: String, public val key: String, payload: ByteArray) {
    private val body: ByteArray = payload.copyOf()

    init {
        require(isText(topic, MAX_TEXT_LENGTH)) { "A topic is 1 to $MAX_TEXT_LENGTH characters without controls" }
        require(isText(key, MAX_TEXT_LENGTH)) { "A key is 1 to $MAX_TEXT_LENGTH characters without controls" }
        require(body.size <= MAX_PAYLOAD_BYTES) { "A payload is at most $MAX_PAYLOAD_BYTES bytes" }
    }

    /**
     * A copy of the body.
     *
     * @since 1.0.0
     */
    public val payload: ByteArray get() = body.copyOf()

    override fun equals(other: Any?): Boolean =
        other is OutboxMessage && other.topic == topic && other.key == key && other.body.contentEquals(body)

    override fun hashCode(): Int = listOf(topic, key, body.contentHashCode()).hashCode()

    override fun toString(): String = "OutboxMessage(topic=$topic, size=${body.size})"
}
