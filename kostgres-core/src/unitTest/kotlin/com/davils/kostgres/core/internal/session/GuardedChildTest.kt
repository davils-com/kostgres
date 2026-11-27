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

package com.davils.kostgres.core.internal.session

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.lang.reflect.Proxy
import java.sql.CallableStatement
import java.sql.Connection
import java.sql.DatabaseMetaData
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Statement
import java.sql.Wrapper
import java.util.concurrent.atomic.AtomicReference

private const val FETCH_SIZE: Int = 7
private const val QUERY: String = "select 1"

private fun fakeOf(type: Class<*>, answers: Map<String, () -> Any?>): Any =
    Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ -> answers[method.name]?.invoke() }

private fun driverConnection(): Connection {
    val raw = AtomicReference<Connection>()
    val statement = AtomicReference<Any>()
    val resultSet = fakeOf(
        type = ResultSet::class.java,
        answers = mapOf("getStatement" to { statement.get() }, "getObject" to { "value" }),
    )
    val answers = mapOf(
        "getConnection" to { raw.get() },
        "executeQuery" to { resultSet },
        "getObject" to { resultSet },
        "getTables" to { resultSet },
        "getFetchSize" to { FETCH_SIZE },
        "getWarnings" to { throw SQLException("closed", "08003") },
    )
    statement.set(fakeOf(type = Statement::class.java, answers = answers))
    val connection = fakeOf(
        type = Connection::class.java,
        answers = mapOf(
            "createStatement" to { statement.get() },
            "prepareStatement" to { fakeOf(type = PreparedStatement::class.java, answers = answers) },
            "prepareCall" to { fakeOf(type = CallableStatement::class.java, answers = answers) },
            "getMetaData" to { fakeOf(type = DatabaseMetaData::class.java, answers = answers) },
        ),
    )
    raw.set(connection as Connection)
    return connection
}

class GuardedChildTest : FunSpec({
    context("the objects a guarded connection hands out") {
        test("lead back to the guard and never to the connection behind it") {
            val guarded = GuardedConnection.of(driverConnection())

            guarded.createStatement().connection shouldBeSameInstanceAs guarded
            guarded.prepareStatement(QUERY).connection shouldBeSameInstanceAs guarded
            guarded.prepareCall("call refresh()").connection shouldBeSameInstanceAs guarded
            guarded.metaData.connection shouldBeSameInstanceAs guarded
            shouldThrow<IllegalStateException> { guarded.createStatement().connection.commit() }
        }

        test("guard the result sets of statements, metadata and cursors") {
            val guarded = GuardedConnection.of(driverConnection())
            val cursor = guarded.prepareCall("call open_cursor()").getObject(1) as ResultSet

            val rows = guarded.createStatement().executeQuery(QUERY)
            val tables = guarded.metaData.getTables(null, null, null, null)

            rows.statement.connection shouldBeSameInstanceAs guarded
            tables.statement.connection shouldBeSameInstanceAs guarded
            cursor.statement.connection shouldBeSameInstanceAs guarded
        }

        test("pass on every other value and every failure of the driver unchanged") {
            val statement = GuardedConnection.of(driverConnection()).createStatement()

            statement.fetchSize shouldBe FETCH_SIZE
            statement.executeQuery(QUERY).getObject(1) shouldBe "value"
            shouldThrow<SQLException> { statement.warnings }.sqlState shouldBe "08003"
        }

        test("unwrap only to the interfaces of the guard itself") {
            val guarded = GuardedConnection.of(driverConnection())
            val prepared = guarded.prepareStatement(QUERY)

            prepared.unwrap(Statement::class.java) shouldBeSameInstanceAs prepared
            prepared.isWrapperFor(Wrapper::class.java) shouldBe true
            prepared.isWrapperFor(CallableStatement::class.java) shouldBe false
            prepared.isWrapperFor(null) shouldBe false
            guarded.isWrapperFor(AutoCloseable::class.java) shouldBe true
            shouldThrow<IllegalStateException> { prepared.unwrap(CallableStatement::class.java) }
            shouldThrow<IllegalStateException> { guarded.metaData.unwrap(String::class.java) }
        }
    }
})
