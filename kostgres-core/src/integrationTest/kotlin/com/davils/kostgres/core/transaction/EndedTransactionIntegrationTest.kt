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
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private suspend fun Database.escapedTransaction(): Transaction {
    var escaped: Transaction? = null
    read { escaped = this } shouldBe Outcome.Success(Unit)
    return checkNotNull(escaped)
}

class EndedTransactionIntegrationTest : FunSpec({
    val server = Servers.secured

    test("refuses a call that reaches a transaction after its block ended") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val late = database.escapedTransaction().execute(statement("select 1"))

            late shouldBe Outcome.Failure(DatabaseFailure.Incompatible(IncompatibleReason.Ended))
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
