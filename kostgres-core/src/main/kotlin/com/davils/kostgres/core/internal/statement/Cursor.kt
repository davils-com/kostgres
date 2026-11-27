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
import java.sql.PreparedStatement
import java.sql.ResultSet

internal class Cursor(private val statement: PreparedStatement, private val rows: ResultSet) {
    private val row = ResultSetRow(rows)

    fun <T> fetch(count: Int, map: (Row) -> T): List<T> {
        val fetched = mutableListOf<T>()
        while (fetched.size < count && rows.next()) fetched += map(row)
        return fetched
    }

    fun close() {
        rows.use { statement.close() }
    }
}
