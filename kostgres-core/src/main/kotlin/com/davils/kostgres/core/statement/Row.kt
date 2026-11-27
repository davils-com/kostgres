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

/**
 * The current row of a result, valid only inside the function that maps it.
 *
 * A column that does not exist fails the statement with the undefined column of the server.
 *
 * @since 1.0.0
 */
public interface Row {
    /**
     * Reads [column] as [type].
     *
     * @param T the Kotlin type of the value.
     * @param column the name of the column.
     * @param type the type to read it as.
     * @return the value.
     * @throws IllegalStateException if the column is SQL `NULL`; read it with [getOrNull] when it may be.
     * @since 1.0.0
     */
    public operator fun <T : Any> get(column: String, type: SqlType<T>): T

    /**
     * Reads [column] as [type].
     *
     * @param T the Kotlin type of the value.
     * @param column the name of the column.
     * @param type the type to read it as.
     * @return the value, or `null` if the column is SQL `NULL`.
     * @since 1.0.0
     */
    public fun <T : Any> getOrNull(column: String, type: SqlType<T>): T?
}
