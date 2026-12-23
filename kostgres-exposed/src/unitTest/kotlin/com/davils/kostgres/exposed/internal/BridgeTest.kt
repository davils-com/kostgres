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

package com.davils.kostgres.exposed.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.SQLException

private fun recorded(calls: MutableList<String>): Connection {
    val loader = Connection::class.java.classLoader
    val proxy = Proxy.newProxyInstance(loader, arrayOf(Connection::class.java)) { _, method, _ ->
        calls += method.name
        false.takeIf { method.returnType == Boolean::class.javaPrimitiveType }
    }
    return proxy as Connection
}

class BridgeTest : FunSpec({
    context("a borrowed connection") {
        test("keeps the transaction from Exposed and passes everything else on") {
            val calls = mutableListOf<String>()
            val borrowed = BorrowedConnection(recorded(calls))
            borrowed.commit()
            borrowed.rollback()
            borrowed.close()
            borrowed.autoCommit = true
            borrowed.isReadOnly = true
            borrowed.transactionIsolation = Connection.TRANSACTION_SERIALIZABLE
            borrowed.isClosed shouldBe false
            borrowed.autoCommit shouldBe false
            borrowed.clearWarnings()
            borrowed.beginRequest()
            borrowed.endRequest()
            borrowed.setShardingKeyIfValid(null, null, 1) shouldBe false
            borrowed.setShardingKeyIfValid(null, 1) shouldBe false
            borrowed.setShardingKey(null, null)
            borrowed.setShardingKey(null)

            calls shouldContainExactly listOf(
                "clearWarnings",
                "beginRequest",
                "endRequest",
                "setShardingKeyIfValid",
                "setShardingKeyIfValid",
                "setShardingKey",
                "setShardingKey",
            )
        }
    }

    context("a refusal of Exposed") {
        test("gives up the exception of the driver it wraps and keeps any other") {
            val driver = SQLException("driver", "23505")
            originalOf(SQLException("exposed", driver)) shouldBeSameInstanceAs driver
            val plain = SQLException("plain")
            originalOf(plain) shouldBeSameInstanceAs plain
            val foreign = SQLException("foreign", IllegalStateException("cause"))
            originalOf(foreign) shouldBeSameInstanceAs foreign
        }
    }
})
