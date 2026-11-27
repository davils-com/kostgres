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

package com.davils.kostgres.exposed

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes

/**
 * The description of how Exposed runs on a database, built by [ExposedBuilder].
 *
 * @since 1.0.0
 */
public class ExposedConfiguration internal constructor(builder: ExposedBuilder) : Validatable {
    /**
     * How many rows a query fetches at once.
     *
     * @since 1.0.0
     */
    public val fetchSize: Int = builder.fetchSize

    /**
     * How many rows a stream buffers.
     *
     * @since 1.0.0
     */
    public val streamBuffer: Int = builder.streamBuffer

    /**
     * Whether a nested transaction of Exposed runs in a savepoint.
     *
     * @since 1.0.0
     */
    public val isNestedTransactionsEnabled: Boolean = builder.isNestedTransactionsEnabled

    override fun ValidationScope.validate() {
        if (fetchSize !in 1..MAX_FETCH_SIZE) {
            fail(::fetchSize, "must be between 1 and $MAX_FETCH_SIZE", ViolationCodes.INVALID_SIZE)
        }
        if (streamBuffer !in 1..MAX_STREAM_BUFFER) {
            fail(::streamBuffer, "must be between 1 and $MAX_STREAM_BUFFER", ViolationCodes.INVALID_SIZE)
        }
    }

    override fun toString(): String = "ExposedConfiguration(fetchSize=$fetchSize, streamBuffer=$streamBuffer)"

    private companion object {
        private const val MAX_FETCH_SIZE: Int = 100_000
        private const val MAX_STREAM_BUFFER: Int = 65_536
    }
}
