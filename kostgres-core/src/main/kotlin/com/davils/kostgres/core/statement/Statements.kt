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
import com.davils.kore.core.collection.immutableList
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.internal.statement.Bindings
import com.davils.kostgres.core.internal.statement.NamedSql

/**
 * Writes a statement with named parameters, such as `select email from users where id = :id`, and binds them.
 *
 * A parameter is a colon followed by a name of letters, digits and underscores; a colon inside a literal, a quoted
 * name, a dollar-quoted body or a comment, and the casts `::` and assignments `:=`, are left alone. A question mark is
 * kept as a question mark. Values always travel as bound parameters, so they never become part of the text.
 *
 * @param sql the statement, at most the largest statement length of [Limits], with at most its largest parameter
 *   count.
 * @param bind binds the parameters.
 * @return the statement.
 * @throws IllegalArgumentException if [sql] is too long, has too many parameters or ends inside a literal, a quoted
 *   name or a comment, if a parameter has no value or a value belongs to no parameter; the message never repeats a
 *   value.
 * @since 1.0.0
 */
public fun statement(sql: String, bind: StatementBuilder.() -> Unit = {}): Statement {
    val parsed = NamedSql.parse(sql)
    val builder = StatementBuilder()
    builder.bind()
    val bindings = Bindings.ordered(parsed, builder.values)
    return Statement(sql = sql, kind = Bindings.kindOf(sql), compiled = parsed.text, bindings = bindings)
}

/**
 * Writes one statement with named parameters, as [statement] does, and adds many sets of parameters to it.
 *
 * @param sql the statement.
 * @param rows adds the sets of parameters.
 * @return the batch.
 * @throws IllegalArgumentException as [statement] and [BatchBuilder.add] do, or if no set of parameters was added.
 * @since 1.0.0
 */
public fun batch(sql: String, rows: BatchBuilder.() -> Unit): Batch {
    val parsed = NamedSql.parse(sql)
    val builder = BatchBuilder(parsed)
    builder.rows()
    require(builder.rows.isNotEmpty()) { "A batch holds at least one set of parameters" }
    return Batch(sql = sql, kind = Bindings.kindOf(sql), compiled = parsed.text, rows = builder.rows.immutableList())
}
