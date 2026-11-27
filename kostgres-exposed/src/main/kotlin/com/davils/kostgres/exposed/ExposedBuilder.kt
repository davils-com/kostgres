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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes how Exposed runs on a database. Invalid options fail [exposed] with an exception, since they are a
 * mistake in code.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ExposedBuilder internal constructor() : ValidatingBuilder<ExposedConfiguration>() {
    override val subject: String get() = "exposed"

    /**
     * How many rows a query fetches from the server at once, from 1 to 100 000; 1000 by default. A query reads its
     * rows through a cursor in batches of this size instead of loading them all.
     *
     * @since 1.0.0
     */
    public var fetchSize: Int = DEFAULT_FETCH_SIZE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many rows a stream buffers between the query and its collector, from 1 to 65 536; 256 by default.
     *
     * @since 1.0.0
     */
    public var streamBuffer: Int = DEFAULT_STREAM_BUFFER
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a nested `transaction` of Exposed runs in a savepoint of its own; off by default, so it joins the
     * enclosing one.
     *
     * @since 1.0.0
     */
    public var isNestedTransactionsEnabled: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): ExposedConfiguration = ExposedConfiguration(this)

    private companion object {
        private const val DEFAULT_FETCH_SIZE: Int = 1_000
        private const val DEFAULT_STREAM_BUFFER: Int = 256
    }
}
