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

package com.davils.kostgres.core.fixture

import java.sql.ResultSet

internal class FakeRows(private val rows: List<Map<String, Any?>>) {
    private var index: Int = -1
    private var isNull: Boolean = false

    fun proxy(): ResultSet {
        val read: FakeHandler = { arguments -> valueOf(arguments) }
        val handlers: Map<String, FakeHandler> = mapOf(
            "next" to { _ -> moved() },
            "wasNull" to { _ -> isNull },
            "getObject" to read,
            "getString" to read,
            "getBigDecimal" to read,
            "getBytes" to read,
            "getArray" to read,
            "getInt" to { arguments -> number(arguments)?.toInt() ?: 0 },
            "getLong" to { arguments -> number(arguments)?.toLong() ?: 0L },
            "getDouble" to { arguments -> number(arguments)?.toDouble() ?: 0.0 },
            "getBoolean" to { arguments -> valueOf(arguments) == true },
        )
        return proxyOf(ResultSet::class.java, handlers)
    }

    private fun moved(): Boolean {
        index += 1
        return index < rows.size
    }

    private fun number(arguments: List<Any?>): Number? = valueOf(arguments) as? Number

    private fun valueOf(arguments: List<Any?>): Any? {
        val row = rows[index]
        val key = arguments.first()
        val position = key as? Int
        val value = position?.let { column -> row.values.toList()[column - 1] } ?: row[key as? String]
        isNull = value == null
        return value
    }
}
