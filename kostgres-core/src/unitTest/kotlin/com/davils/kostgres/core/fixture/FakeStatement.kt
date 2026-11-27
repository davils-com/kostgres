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

import java.sql.PreparedStatement

internal class FakeStatement(private val sql: String?, private val answer: (String) -> FakeAnswer) {
    private var batches: Int = 0
    private var last: FakeAnswer? = null

    fun proxy(): PreparedStatement {
        val handlers: Map<String, FakeHandler> = mapOf(
            "execute" to { arguments -> answered(arguments).rows.isNotEmpty() },
            "executeQuery" to { arguments -> fakeRows(answered(arguments).rows) },
            "executeUpdate" to { arguments -> answered(arguments).count.toInt() },
            "getLargeUpdateCount" to { _ -> last?.count ?: -1L },
            "addBatch" to { _ -> batches += 1 },
            "executeLargeBatch" to { arguments -> LongArray(batches) { answered(arguments).count } },
        )
        return proxyOf(PreparedStatement::class.java, handlers)
    }

    private fun answered(arguments: List<Any?>): FakeAnswer {
        val text = arguments.firstOrNull() as? String ?: sql
        val given = answer(checkNotNull(text) { "A fake statement runs no text" })
        given.failure?.let { failure -> throw failure }
        last = given
        return given
    }
}
