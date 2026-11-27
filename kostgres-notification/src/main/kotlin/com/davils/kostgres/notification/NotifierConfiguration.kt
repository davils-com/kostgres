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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes
import kotlin.time.Duration

/**
 * The description of a notifier, built by [NotifierBuilder].
 *
 * @since 1.0.0
 */
public class NotifierConfiguration internal constructor(builder: NotifierBuilder) : Validatable {
    /**
     * How many notifications a subscription buffers.
     *
     * @since 1.0.0
     */
    public val bufferCapacity: Int = builder.bufferCapacity

    /**
     * How long the listener waits in one call to the server.
     *
     * @since 1.0.0
     */
    public val pollInterval: Duration = builder.pollInterval

    /**
     * The first pause before the listener opens its connection again.
     *
     * @since 1.0.0
     */
    public val retry: Duration = builder.retry

    /**
     * The longest pause between two attempts to open the connection.
     *
     * @since 1.0.0
     */
    public val maxRetry: Duration = builder.maxRetry

    override fun ValidationScope.validate() {
        if (bufferCapacity !in 1..MAX_BUFFER) {
            fail(::bufferCapacity, "must be between 1 and $MAX_BUFFER", ViolationCodes.INVALID_SIZE)
        }
        if (pollInterval < MIN_POLL || !pollInterval.isFinite()) {
            fail(::pollInterval, "must be finite and at least $MIN_POLL", ViolationCodes.INVALID_DURATION)
        }
        if (!retry.isPositive() || retry > maxRetry) {
            fail(::retry, "must be positive and not longer than maxRetry", ViolationCodes.TIMEOUT_ORDER)
        }
    }

    override fun toString(): String =
        "NotifierConfiguration(bufferCapacity=$bufferCapacity, pollInterval=$pollInterval)"

    private companion object {
        private const val MAX_BUFFER: Int = 65_536
        private val MIN_POLL: Duration = Duration.parse("10ms")
    }
}
