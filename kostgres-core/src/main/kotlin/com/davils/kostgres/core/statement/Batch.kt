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

package com.davils.kostgres.core.statement

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kostgres.core.internal.statement.Bound

/**
 * One statement with many sets of parameters, sent to the server together, built by [batch].
 *
 * @since 1.0.0
 */
public class Batch internal constructor(
    /**
     * The text of the statement as it was written, with its named parameters.
     *
     * @since 1.0.0
     */
    public val sql: String,
    /**
     * The first keyword of the statement in lower case, such as `insert`, or `other`.
     *
     * @since 1.0.0
     */
    public val kind: String,
    internal val compiled: String,
    internal val rows: List<List<Bound<*>>>,
) {
    /**
     * How many sets of parameters the batch sends.
     *
     * @since 1.0.0
     */
    public val size: Int get() = rows.size

    /**
     * The values of the parameters of every row, each in the order they appear in the statement, for the test
     * support of Kostgres. They may be secrets, so nothing else reads or prints them.
     *
     * @since 1.0.0
     */
    @DavilsInternal
    public val values: List<List<Any?>> get() = rows.map { row -> row.map { bound -> bound.value } }

    override fun toString(): String = "Batch(kind=$kind, size=$size)"
}
