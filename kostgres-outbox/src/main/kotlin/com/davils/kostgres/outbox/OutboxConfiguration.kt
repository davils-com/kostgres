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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.name.Identifier
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

/**
 * The description of an outbox, built by [OutboxBuilder].
 *
 * @since 1.0.0
 */
public class OutboxConfiguration internal constructor(builder: OutboxBuilder) : Validatable {
    /**
     * The schema of the tables.
     *
     * @since 1.0.0
     */
    public val schema: Identifier = builder.schema

    /**
     * How many messages a relay claims at once.
     *
     * @since 1.0.0
     */
    public val batchSize: Int = builder.batchSize

    /**
     * How long a relay waits before it looks again.
     *
     * @since 1.0.0
     */
    public val pollInterval: Duration = builder.pollInterval

    /**
     * How long a claimed message stays with its relay.
     *
     * @since 1.0.0
     */
    public val lease: Duration = builder.lease

    /**
     * How long one call to the publisher may take.
     *
     * @since 1.0.0
     */
    public val publishTimeout: Duration = builder.publishTimeout

    /**
     * How many attempts a message gets.
     *
     * @since 1.0.0
     */
    public val maxAttempts: Int = builder.maxAttempts

    /**
     * The first pause after a failed attempt.
     *
     * @since 1.0.0
     */
    public val retry: Duration = builder.retry

    /**
     * The longest pause between two attempts.
     *
     * @since 1.0.0
     */
    public val maxRetry: Duration = builder.maxRetry

    override fun ValidationScope.validate() {
        if (batchSize !in 1..MAX_BATCH) {
            fail(::batchSize, "must be between 1 and $MAX_BATCH", ViolationCodes.INVALID_SIZE)
        }
        if (maxAttempts !in 1..MAX_ATTEMPTS) {
            fail(::maxAttempts, "must be between 1 and $MAX_ATTEMPTS", ViolationCodes.INVALID_SIZE)
        }
        if (pollInterval !in MIN_POLL..MAX_POLL) {
            fail(::pollInterval, "must be between $MIN_POLL and $MAX_POLL", ViolationCodes.INVALID_DURATION)
        }
        if (publishTimeout !in MIN_TIMEOUT..<lease) {
            fail(::publishTimeout, "must be positive and shorter than lease", ViolationCodes.TIMEOUT_ORDER)
        }
        if (lease > MAX_LEASE) {
            fail(::lease, "must not be longer than $MAX_LEASE", ViolationCodes.INVALID_DURATION)
        }
        if (!retry.isPositive() || retry > maxRetry) {
            fail(::retry, "must be positive and not longer than maxRetry", ViolationCodes.TIMEOUT_ORDER)
        }
        if (!maxRetry.isFinite()) {
            fail(::maxRetry, "must be finite", ViolationCodes.INVALID_DURATION)
        }
    }

    override fun toString(): String = "OutboxConfiguration(schema=$schema, batchSize=$batchSize, lease=$lease)"

    private companion object {
        private const val MAX_BATCH: Int = 1_000
        private const val MAX_ATTEMPTS: Int = 10_000
        private val MIN_POLL: Duration = 10.milliseconds
        private val MAX_POLL: Duration = 1.hours
        private val MIN_TIMEOUT: Duration = 1.milliseconds
        private val MAX_LEASE: Duration = 1.hours
    }
}
