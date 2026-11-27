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

import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.andWhere

/**
 * How many rows a page holds unless asked otherwise.
 *
 * @since 1.0.0
 */
public const val DEFAULT_PAGE_SIZE: Int = 50

/**
 * The most rows a page holds.
 *
 * @since 1.0.0
 */
public const val MAX_PAGE_SIZE: Int = 1000

private val PAGE_SIZES: IntRange = 1..MAX_PAGE_SIZE

private val DESCENDING: Set<SortOrder> = setOf(SortOrder.DESC, SortOrder.DESC_NULLS_FIRST, SortOrder.DESC_NULLS_LAST)

/**
 * Reads the page of this query that follows [after] in the order of [key], by the key instead of an offset, so a page
 * costs the same however deep it lies and rows written meanwhile neither repeat nor go missing. [key] must be unique
 * and not null. The query is narrowed and ordered in place, so it serves one page.
 *
 * @receiver the query, which the page narrows and orders.
 * @param K the type of the key.
 * @param R the type of a row.
 * @param key the column the rows are ordered by.
 * @param after the key of the last row of the previous page, or `null` for the first page.
 * @param size how many rows the page holds, from 1 to [MAX_PAGE_SIZE].
 * @param order the direction of the order.
 * @param transform turns a row into an item.
 * @return the page.
 * @throws IllegalArgumentException if [size] is out of range.
 * @since 1.0.0
 */
public fun <K : Comparable<K>, R> Query.page(
    key: Column<K>,
    after: K? = null,
    size: Int = DEFAULT_PAGE_SIZE,
    order: SortOrder = SortOrder.ASC,
    transform: (ResultRow) -> R,
): Page<R, K> {
    require(size in PAGE_SIZES) { "A page holds 1 to $MAX_PAGE_SIZE rows, but $size were asked for" }
    if (after != null) andWhere { beyond(key = key, bound = after, order = order) }
    val ordered = orderBy(key, order)
    val rows = ordered.limit(size + 1).toList()
    val shown = rows.take(size)
    val last = shown.lastOrNull()?.get(key)
    return Page(items = shown.map(transform), next = last.takeIf { rows.size > size })
}

/**
 * Reads the page of this query that follows [after] in the order of [first] and then [second], as [page] with one
 * key does, for rows whose first key repeats, such as the time they were created. The pair of keys must be unique
 * and neither may be null.
 *
 * @receiver the query, which the page narrows and orders.
 * @param A the type of the first key.
 * @param B the type of the second key.
 * @param R the type of a row.
 * @param first the column the rows are ordered by first.
 * @param second the column that orders rows with the same [first].
 * @param after the keys of the last row of the previous page, or `null` for the first page.
 * @param size how many rows the page holds, from 1 to [MAX_PAGE_SIZE].
 * @param order the direction of the order, the same for both keys.
 * @param transform turns a row into an item.
 * @return the page.
 * @throws IllegalArgumentException if [size] is out of range.
 * @since 1.0.0
 */
@Suppress("LongParameterList")
public fun <A : Comparable<A>, B : Comparable<B>, R> Query.page(
    first: Column<A>,
    second: Column<B>,
    after: Keyset<A, B>? = null,
    size: Int = DEFAULT_PAGE_SIZE,
    order: SortOrder = SortOrder.ASC,
    transform: (ResultRow) -> R,
): Page<R, Keyset<A, B>> {
    require(size in PAGE_SIZES) { "A page holds 1 to $MAX_PAGE_SIZE rows, but $size were asked for" }
    if (after != null) andWhere { beyond(first = first, second = second, bound = after, order = order) }
    val ordered = orderBy(first to order, second to order)
    val rows = ordered.limit(size + 1).toList()
    val shown = rows.take(size)
    val last = shown.lastOrNull()?.let { row -> Keyset(first = row[first], second = row[second]) }
    return Page(items = shown.map(transform), next = last.takeIf { rows.size > size })
}

private fun <K : Comparable<K>> beyond(key: Column<K>, bound: K, order: SortOrder): Op<Boolean> {
    if (order in DESCENDING) return key less bound
    return key greater bound
}

private fun <A : Comparable<A>, B : Comparable<B>> beyond(
    first: Column<A>,
    second: Column<B>,
    bound: Keyset<A, B>,
    order: SortOrder,
): Op<Boolean> {
    val tie = first eq bound.first and beyond(key = second, bound = bound.second, order = order)
    return beyond(key = first, bound = bound.first, order = order) or tie
}
