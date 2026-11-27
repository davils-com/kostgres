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

import java.sql.Connection
import java.sql.ResultSet
import java.sql.SQLException

internal fun fakeConnection(answer: (String) -> FakeAnswer = { FakeAnswer() }): Connection {
    val handlers: Map<String, FakeHandler> = mapOf(
        "prepareStatement" to { arguments ->
            FakeStatement(
                sql = arguments.first() as? String,
                answer = answer,
            ).proxy()
        },
        "createStatement" to { _ -> FakeStatement(sql = null, answer = answer).proxy() },
        "unwrap" to { _ -> throw SQLException("A fake connection unwraps to nothing", "0A000") },
        "isValid" to { _ -> true },
    )
    return proxyOf(Connection::class.java, handlers)
}

internal fun fakeRows(rows: List<Map<String, Any?>>): ResultSet = FakeRows(rows).proxy()

internal fun sqlFailure(state: String): SQLException = SQLException("scripted", state)
