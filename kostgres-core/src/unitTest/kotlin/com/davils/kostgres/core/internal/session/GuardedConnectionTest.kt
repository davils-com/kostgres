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
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.SQLException
import java.sql.Savepoint

private fun answerOf(name: String): Any? {
    if (name == "isReadOnly") throw SQLException("closed", "08003")
    return "public".takeIf { name == "getSchema" }
}

private fun recording(calls: MutableList<String>): Connection {
    val type = Connection::class.java
    val connection = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
        calls += method.name
        answerOf(method.name)
    }
    return connection as Connection
}

class GuardedConnectionTest : FunSpec({
    context("a guarded connection") {
        test("passes ordinary calls through to the connection of the transaction") {
            val calls = mutableListOf<String>()
            val guarded = GuardedConnection.of(recording(calls))

            guarded.schema shouldBe "public"
            guarded.clearWarnings()
            calls shouldContainExactly listOf("getSchema", "clearWarnings")
        }

        test("hands on the failure of the driver unchanged") {
            val guarded = GuardedConnection.of(recording(mutableListOf()))

            shouldThrow<SQLException> { guarded.isReadOnly }.sqlState shouldBe "08003"
        }

        test("refuses to end, close or reconfigure the transaction") {
            val calls = mutableListOf<String>()
            val guarded = GuardedConnection.of(recording(calls))

            shouldThrow<IllegalStateException> { guarded.commit() }
            shouldThrow<IllegalStateException> { guarded.rollback() }
            shouldThrow<IllegalStateException> { guarded.close() }
            shouldThrow<IllegalStateException> { guarded.autoCommit = true }
            shouldThrow<IllegalStateException> { guarded.transactionIsolation = Connection.TRANSACTION_NONE }
            shouldThrow<IllegalStateException> { guarded.isReadOnly = false }
            shouldThrow<IllegalStateException> { guarded.schema = "other" }
            calls shouldBe emptyList()
        }

        test("lets a module roll back to a savepoint of its own") {
            val calls = mutableListOf<String>()
            val guarded = GuardedConnection.of(recording(calls))

            guarded.rollback(null as Savepoint?)
            calls shouldContainExactly listOf("rollback")
        }

        test("never hands out the connection behind it") {
            val guarded = GuardedConnection.of(recording(mutableListOf()))

            guarded.unwrap(Connection::class.java) shouldBeSameInstanceAs guarded
            guarded.isWrapperFor(Connection::class.java) shouldBe true
            guarded.isWrapperFor(String::class.java) shouldBe false
            shouldThrow<IllegalStateException> { guarded.unwrap(String::class.java) }
        }
    }
})
