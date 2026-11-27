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

package com.davils.kostgres.core.statement

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

private const val SECRET: String = "s3cret-value"
private const val NAME_PREVIEW: Int = 12
private const val TABLE: String = "table"
private val ORDERS: Identifier = Identifier("orders")

private fun described(text: String): String {
    val preview = text.take(NAME_PREVIEW)
    return "refuses the name '$preview' of ${text.length} characters"
}

private val hostile: List<String> = listOf(
    """orders"; drop table users; --""",
    "Orders",
    "orders name",
    "orders\u0000",
    "1orders",
    "",
    "a".repeat(64),
)

class StatementTest : FunSpec({
    context("the values of a statement") {
        test("travel as bound parameters and never enter its text") {
            val written = statement("select * from users where email = :email") { text(name = "email", value = SECRET) }

            written.compiled shouldBe "select * from users where email = ?"
            written.compiled shouldNotContain SECRET
            written.parameterCount shouldBe 1
            written.kind shouldBe "select"
        }

        test("are refused when one is missing or belongs to no parameter, without repeating the value") {
            val missing = shouldThrow<IllegalArgumentException> { statement("select :a") }
            val unused = shouldThrow<IllegalArgumentException> {
                statement("select 1") { text(name = "b", value = SECRET) }
            }

            missing.message.orEmpty() shouldNotContain SECRET
            unused.message.orEmpty() shouldNotContain SECRET
        }
    }

    context("a name chosen at run time") {
        test("enters the text only as a quoted identifier") {
            val written = statement("select * from :table where id = :id") {
                identifier(TABLE, ORDERS)
                long("id", 1)
            }

            written.compiled shouldBe """select * from "orders" where id = ?"""
            written.parameterCount shouldBe 1
        }

        test("enters the text with its schema, quoted part by part") {
            val name = QualifiedName(schema = Identifier("billing"), name = Identifier("invoices"))
            val written = statement("select * from :table") { identifier(TABLE, name) }

            written.compiled shouldBe """select * from "billing"."invoices""""
        }

        test("is refused when the same parameter is also bound as a value") {
            shouldThrow<IllegalArgumentException> {
                statement("select * from :table") {
                    identifier(TABLE, ORDERS)
                    text(name = TABLE, value = "orders")
                }
            }
        }

        withTests(nameFn = ::described, ts = hostile) { text ->
            shouldThrow<IllegalArgumentException> { Identifier(text) }
            Identifier.parseOrNull(text) shouldBe null
        }
    }

    context("a batch") {
        test("needs at least one set of parameters") {
            shouldThrow<IllegalArgumentException> { batch("insert into t values (:v)") {} }
        }

        test("binds every set in order") {
            val written = batch("insert into t values (:v)") {
                add { long("v", 1) }
                add { long("v", 2) }
            }

            written.size shouldBe 2
            written.values shouldBe listOf(listOf(1L), listOf(2L))
        }
    }
})
