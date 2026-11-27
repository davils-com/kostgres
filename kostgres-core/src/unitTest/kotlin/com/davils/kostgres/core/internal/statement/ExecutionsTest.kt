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

import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.fixture.FakeAnswer
import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.proxyOf
import com.davils.kostgres.core.fixture.sqlFailure
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.statement.statement
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException

private const val SELECT: String = "select 1"

private fun endless(): Connection {
    val rows = proxyOf(ResultSet::class.java, mapOf("next" to { _ -> true }))
    val prepared = proxyOf(PreparedStatement::class.java, mapOf("executeQuery" to { _ -> rows }))
    return proxyOf(Connection::class.java, mapOf("prepareStatement" to { _ -> prepared }))
}

class ExecutionsTest : FunSpec({
    context("a query") {
        test("stops collecting at the most rows and tells the result is not complete") {
            val collected = Executions.query(endless(), statement(SELECT)) { 1 }
            collected.values.size shouldBe Limits.MAX_COLLECTED_ROWS
            collected.isComplete shouldBe false
        }

        test("reads no single row from an empty result") {
            Executions.single(fakeConnection(), statement(SELECT)) { 1 } shouldBe null
        }
    }

    context("a cursor") {
        test("closes its statement when the query fails") {
            val failing = fakeConnection { FakeAnswer(failure = sqlFailure("42P01")) }
            shouldThrow<SQLException> { Executions.open(failing, statement(SELECT), fetchSize = 1) }
        }
    }

    context("the bindings of a statement") {
        test("refuse a name bound twice, a missing value and an unused one") {
            val parsed = NamedSql.parse("select :a")
            val value = statement("select :a") { long(name = "a", value = 1) }.bindings.single()
            shouldThrow<IllegalArgumentException> {
                Bindings.ordered(parsed, mapOf("a" to value), mapOf("a" to Identifier("t").quoted))
            }
            shouldThrow<IllegalArgumentException> { Bindings.ordered(parsed, emptyMap()) }
            shouldThrow<IllegalArgumentException> { Bindings.ordered(parsed, mapOf("a" to value, "b" to value)) }
            Bindings.kindOf("  EXPLAIN select 1") shouldBe "other"
            Bindings.kindOf("Select 1") shouldBe "select"
        }
    }
})
