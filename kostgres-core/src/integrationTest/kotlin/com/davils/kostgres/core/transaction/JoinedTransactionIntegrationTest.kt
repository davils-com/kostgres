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

package com.davils.kostgres.core.transaction

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val OUTER: String = "4s"
private const val INNER: String = "1s"
private const val STATEMENT_TIMEOUT: String = "statement_timeout"

private suspend fun Transaction.setting(name: String): String {
    val shown = single(
        statement("select current_setting(:name) as value") { text(name = "name", value = name) },
    ) { row ->
        row["value", SqlType.Text]
    }
    return checkNotNull(shown.bind())
}

class JoinedTransactionIntegrationTest : FunSpec({
    val server = Servers.secured

    test("tightens the timeouts of a joined block and restores them after it") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val outer: TransactionOptionsBuilder.() -> Unit = {
                statementTimeout = 4.seconds
                lockTimeout = 2.seconds
            }
            val seen = database.read(outer) {
                val before = setting(STATEMENT_TIMEOUT)
                val stricter: TransactionOptionsBuilder.() -> Unit = {
                    statementTimeout = 1.seconds
                    lockTimeout = 500.milliseconds
                }
                val inner = database.read(stricter) { setting(STATEMENT_TIMEOUT) }
                listOf(before, inner.bind(), setting(STATEMENT_TIMEOUT))
            }
            seen shouldBe Outcome.Success(listOf(OUTER, INNER, OUTER))
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("shows the operation of a transaction behind the application name") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val shown = database.read({ operation = "billing.charge" }) { setting("application_name") }
            shown shouldBe Outcome.Success("${TestDatabases.APPLICATION} billing.charge")
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
