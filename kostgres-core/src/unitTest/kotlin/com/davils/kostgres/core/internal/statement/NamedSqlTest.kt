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
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe

private val parameterized: List<Triple<String, String, List<String>>> = listOf(
    Triple(first = "select :id", second = "select ?", third = listOf("id")),
    Triple(first = "select :a, :b_2, :a", second = "select ?, ?, ?", third = listOf("a", "b_2", "a")),
    Triple(first = "select :id::text", second = "select ?::text", third = listOf("id")),
    Triple(first = "select e':x' || :y", second = "select e':x' || ?", third = listOf("y")),
    Triple(first = "select ? = :x", second = "select ?? = ?", third = listOf("x")),
    Triple(first = "select a\$b\$ || :x", second = "select a\$b\$ || ?", third = listOf("x")),
    Triple(first = "select 1 -- c\r:x", second = "select 1 -- c\r?", third = listOf("x")),
    Triple(first = "select \u00e9E'\\' , :x, ''", second = "select \u00e9E'\\' , ?, ''", third = listOf("x")),
    Triple(first = "select :doc?'key'", second = "select ? ??'key'", third = listOf("doc")),
    Triple(first = "'a' || :x", second = "'a' || ?", third = listOf("x")),
    Triple(first = "select a\$\$ || :x", second = "select a\$\$ || ?", third = listOf("x")),
)

private val positional: List<String> = listOf(
    "select \$1",
    "select \$1\$ || :x",
)

private val unterminated: List<String> = listOf(
    "select 'open",
    "select \"open",
    "select E'open\\'",
    "select /* open",
    "select \$x\$ open",
)

private val untouched: List<String> = listOf(
    "select 'a :b c'",
    "select E'it\\'s :b'",
    "select 'it''s :b'",
    "select \":b\"",
    "select 1 -- :b\n",
    "select 1 -- :b",
    "select 1 /* :b /* :c */ :d */",
    "select \$\$ :b \$\$",
    "select \$tag\$ :b \$tag\$",
    "select \$\u00e9\$ :b \$\u00e9\$",
    "select \$a1\$ :b \$a1\$",
    "\$\$ :b \$\$",
    "select \$",
    "select a\$1",
    "select \$-\$",
    "select \$a-\$",
    "select 1::int",
    "select :=1",
    "select 1 : 2",
    "select 'x':",
)

class NamedSqlTest : FunSpec({
    context("a named parameter") {
        withTests(nameFn = { case -> case.first }, ts = parameterized) { (source, text, names) ->
            val parsed = NamedSql.parse(source)

            parsed.text shouldBe text
            parsed.names shouldBe names
        }
    }

    context("text that only looks like a parameter") {
        withTests(ts = untouched) { source ->
            val parsed = NamedSql.parse(source)

            parsed.text shouldBe source
            parsed.names shouldBe emptyList()
        }
    }

    context("a parameter by position") {
        withTests(ts = positional) { source ->
            shouldThrow<IllegalArgumentException> { NamedSql.parse(source) }
        }
    }

    context("an unterminated literal, quoted name or comment") {
        withTests(ts = unterminated) { source ->
            shouldThrow<IllegalArgumentException> { NamedSql.parse(source) }
        }
    }

    context("the limits") {
        test("accept a statement of the largest length and refuse one character more") {
            val longest = "select 1" + " ".repeat(Limits.MAX_STATEMENT_LENGTH - "select 1".length)

            NamedSql.parse(longest).text shouldBe longest
            shouldThrow<IllegalArgumentException> { NamedSql.parse("$longest ") }
        }

        test("accept the largest count of parameters and refuse one more") {
            val most = "select " + List(Limits.MAX_PARAMETERS) { ":p" }.joinToString(",")

            NamedSql.parse(most).names.size shouldBe Limits.MAX_PARAMETERS
            shouldThrow<IllegalArgumentException> { NamedSql.parse("$most,:p") }
        }
    }

    context("names in the text") {
        test("replace their parameters and keep every other parameter bound") {
            val parsed = NamedSql.parse("select * from :table where id = :id")

            parsed.compiled(mapOf("table" to "\"orders\"")) shouldBe "select * from \"orders\" where id = ?"
        }
    }
})
