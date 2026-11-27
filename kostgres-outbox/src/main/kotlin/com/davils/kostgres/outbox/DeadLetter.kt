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
 * A message the relay gave up on after the most attempts the outbox allows.
 *
 * @property id the identity of the message.
 * @property message the message.
 * @property attempts how many times the relay tried it.
 * @property createdAt when the message was written.
 * @property failedAt when the relay gave up.
 * @property error the class of what the last attempt threw; never its message, which may hold foreign text.
 * @since 1.0.0
 */
public class DeadLetter internal constructor(
    public val id: Uuid,
    public val message: OutboxMessage,
    public val attempts: Int,
    public val createdAt: Instant,
    public val failedAt: Instant,
    public val error: String,
) {
    override fun toString(): String = "DeadLetter(id=$id, topic=${message.topic}, attempts=$attempts, error=$error)"
}
