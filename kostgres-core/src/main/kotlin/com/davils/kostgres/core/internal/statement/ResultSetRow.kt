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

package com.davils.kostgres.core.internal.statement

import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import java.sql.ResultSet

internal class ResultSetRow(private val rows: ResultSet) : Row {
    override fun <T : Any> get(column: String, type: SqlType<T>): T =
        checkNotNull(type.read(rows, column)) { "The column $column is null; read it with getOrNull" }

    override fun <T : Any> getOrNull(column: String, type: SqlType<T>): T? = type.read(rows, column)
}
