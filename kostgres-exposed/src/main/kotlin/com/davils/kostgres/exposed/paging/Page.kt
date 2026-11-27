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
 * One page of rows and where the next one starts.
 *
 * @param R the type of a row.
 * @param K the type of the key the rows are ordered by.
 * @property items the rows of the page.
 * @property next the key of the last row, to pass as `after` for the next page, or `null` on the last page.
 * @since 1.0.0
 */
public class Page<out R, out K> internal constructor(public val items: List<R>, public val next: K?) {
    override fun equals(other: Any?): Boolean = other is Page<*, *> && other.items == items && other.next == next

    override fun hashCode(): Int = listOf(items, next).hashCode()

    override fun toString(): String = "Page(${items.size} items, hasNext=${next != null})"
}
