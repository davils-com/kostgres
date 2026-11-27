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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kostgres.core.name.Identifier
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes an outbox. Invalid options fail [outbox] with an exception, since they are a mistake in code.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class OutboxBuilder internal constructor() : ValidatingBuilder<OutboxConfiguration>() {
    override val subject: String get() = "outbox"

    /**
     * The schema of the tables of the outbox and the inbox; `kostgres_outbox` by default.
     *
     * @since 1.0.0
     */
    public var schema: Identifier = DEFAULT_SCHEMA
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many messages a relay claims at once, from 1 to 1000; 100 by default.
     *
     * @since 1.0.0
     */
    public var batchSize: Int = DEFAULT_BATCH
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a relay waits before it looks again once it found fewer messages than [batchSize]; one second by
     * default, from ten milliseconds to an hour.
     *
     * @since 1.0.0
     */
    public var pollInterval: Duration = DEFAULT_POLL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a claimed message stays with the relay that claimed it; a message whose relay died is claimed again
     * after it. One minute by default, longer than [publishTimeout].
     *
     * @since 1.0.0
     */
    public var lease: Duration = DEFAULT_LEASE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long one call to the publisher may take before the attempt counts as failed, at least a millisecond and
     * shorter than [lease]; ten seconds by default.
     *
     * @since 1.0.0
     */
    public var publishTimeout: Duration = DEFAULT_PUBLISH_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many attempts a message gets before it becomes a [DeadLetter], from 1 to 10 000; 20 by default.
     *
     * @since 1.0.0
     */
    public var maxAttempts: Int = DEFAULT_ATTEMPTS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The pause after the first failed attempt of a message, and after the first failed claim; one second by
     * default, growing with jitter up to [maxRetry].
     *
     * @since 1.0.0
     */
    public var retry: Duration = DEFAULT_RETRY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The longest pause between two attempts; five minutes by default.
     *
     * @since 1.0.0
     */
    public var maxRetry: Duration = DEFAULT_MAX_RETRY
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): OutboxConfiguration = OutboxConfiguration(this)

    private companion object {
        private val DEFAULT_SCHEMA: Identifier = Identifier("kostgres_outbox")
        private const val DEFAULT_BATCH: Int = 100
        private const val DEFAULT_ATTEMPTS: Int = 20
        private val DEFAULT_POLL: Duration = 1.seconds
        private val DEFAULT_LEASE: Duration = 1.minutes
        private val DEFAULT_PUBLISH_TIMEOUT: Duration = 10.seconds
        private val DEFAULT_RETRY: Duration = 1.seconds
        private val DEFAULT_MAX_RETRY: Duration = 5.minutes
    }
}
