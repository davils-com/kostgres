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

package com.davils.kostgres.exposed.paging

/**
 * A key of two columns that orders rows when the first alone does not tell them apart, such as the time a row was
 * created and its identity.
 *
 * @param A the type of the first part.
 * @param B the type of the second part.
 * @property first the first part.
 * @property second the second part, which decides between rows with the same [first].
 * @since 1.0.0
 */
public class Keyset<out A : Any, out B : Any>(public val first: A, public val second: B) {
    override fun equals(other: Any?): Boolean = other is Keyset<*, *> && other.first == first && other.second == second

    override fun hashCode(): Int = listOf(first, second).hashCode()

    override fun toString(): String = "Keyset($first, $second)"
}
