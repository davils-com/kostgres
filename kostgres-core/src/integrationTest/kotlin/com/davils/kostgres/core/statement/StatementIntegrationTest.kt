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

package com.davils.kostgres.core.statement

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.toList

private const val ROWS: Long = 2_500
private const val FETCH: Int = 100
private val TABLE: Identifier = Identifier("events")

class StatementIntegrationTest : FunSpec({
    val server = Servers.secured

    test("streams a large result through a cursor and binds a table chosen at run time") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val written = database.transaction {
                execute(statement("create table :table (id bigint primary key)") { identifier("table", TABLE) }).bind()
                val rows = batch("insert into events values (:id)") {
                    for (id in 1..ROWS) add { long(name = "id", value = id) }
                }
                batch(rows).bind().size
            }
            written shouldBe Outcome.Success(ROWS.toInt())
            val streamed = database.read {
                val ids = statement("select id from :table order by id") { identifier("table", TABLE) }
                rows(ids, fetchSize = FETCH) { row -> row["id", SqlType.Int8] }.toList()
            }
            streamed shouldBe Outcome.Success((1..ROWS).toList())
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
