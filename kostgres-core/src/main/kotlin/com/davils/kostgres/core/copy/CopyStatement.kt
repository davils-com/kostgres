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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.core.copy

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName

/**
 * What a `COPY` reads into or writes out of: a table, some of its columns and the format of the data.
 *
 * The statement is written from identifiers and a fixed format only, so nothing of the data reaches its text.
 *
 * @property table the table.
 * @property columns the columns in the order of the data, or empty for every column in the order of the table.
 * @property format the format of the data.
 * @throws IllegalArgumentException if [columns] names a column twice or more than the most columns of [Limits].
 * @since 1.0.0
 */
public class CopyStatement(
    public val table: QualifiedName,
    columns: List<Identifier> = emptyList(),
    public val format: CopyFormat = CopyFormat.Text,
) {
    /**
     * The columns in the order of the data.
     *
     * @since 1.0.0
     */
    public val columns: List<Identifier> = columns.immutableList()

    init {
        require(this.columns.size <= Limits.MAX_COPY_COLUMNS) {
            "A copy names at most ${Limits.MAX_COPY_COLUMNS} columns"
        }
        require(this.columns.distinct().size == this.columns.size) { "A copy names every column once" }
    }

    internal val into: String get() = "copy ${target()} from stdin with (${format.clause})"

    internal val out: String get() = "copy ${target()} to stdout with (${format.clause})"

    override fun equals(other: Any?): Boolean =
        other is CopyStatement && other.table == table && other.columns == columns && other.format == format

    override fun hashCode(): Int = listOf(table, columns, format).hashCode()

    override fun toString(): String = "CopyStatement(table=$table, columns=$columns, format=$format)"

    private fun target(): String {
        if (columns.isEmpty()) return table.quoted
        val listed = columns.joinToString { column -> column.quoted }
        return "${table.quoted} ($listed)"
    }
}
