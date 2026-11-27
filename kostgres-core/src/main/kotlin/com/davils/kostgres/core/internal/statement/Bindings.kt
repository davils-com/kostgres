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

internal object Bindings {
    private const val OTHER: String = "other"

    private val KINDS: Set<String> = setOf(
        "select", "insert", "update", "delete", "merge", "with", "values", "call", "do",
        "create", "alter", "drop", "truncate", "grant", "revoke", "lock", "copy", "refresh", "vacuum", "analyze",
    )

    fun ordered(
        parsed: NamedSql,
        values: Map<String, Bound<*>>,
        identifiers: Map<String, String> = emptyMap(),
    ): List<Bound<*>> {
        val twice = identifiers.keys.firstOrNull { name -> name in values }
        twice?.let { name -> refuse("The parameter :$name of a statement is bound as a value and as a name") }
        val names = parsed.names.filter { name -> name !in identifiers }
        val missing = names.firstOrNull { name -> name !in values }
        missing?.let { name -> refuse("The parameter :$name of a statement has no value") }
        val unused = (values.keys + identifiers.keys).firstOrNull { name -> name !in parsed.names }
        unused?.let { name -> refuse("The value :$name is not a parameter of its statement") }
        return names.map { name -> values.getValue(name) }
    }

    private fun refuse(message: String): Nothing = throw IllegalArgumentException(message)

    fun kindOf(sql: String): String {
        val word = sql
            .trimStart()
            .takeWhile { character -> character.isLetter() }
        val kind = word.lowercase()
        return kind.takeIf { found -> found in KINDS } ?: OTHER
    }
}
