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
 * A statement with its parameters bound, built by [statement].
 *
 * @since 1.0.0
 */
public class Statement internal constructor(
    /**
     * The text of the statement as it was written, with its named parameters.
     *
     * @since 1.0.0
     */
    public val sql: String,
    /**
     * The first keyword of the statement in lower case, such as `select`, or `other`; spans and meters name a
     * statement by it and never by its text.
     *
     * @since 1.0.0
     */
    public val kind: String,
    internal val compiled: String,
    internal val bindings: List<Bound<*>>,
) {
    /**
     * How many parameters the statement binds.
     *
     * @since 1.0.0
     */
    public val parameterCount: Int get() = bindings.size

    /**
     * The values of the parameters in the order they appear in the statement, for the test support of Kostgres,
     * which records what a statement would have sent. They may be secrets, so nothing else reads or prints them.
     *
     * @since 1.0.0
     */
    @DavilsInternal
    public val values: List<Any?> get() = bindings.map { bound -> bound.value }

    override fun toString(): String = "Statement(kind=$kind, parameters=$parameterCount)"
}
