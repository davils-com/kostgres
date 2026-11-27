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

package com.davils.kostgres.core

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.milliseconds

class DatabaseIntegrationTest : FunSpec({
    val server = Servers.secured

    test("connects over TLS, writes, reads and maps a unique violation") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            database.connect().getOrNull()?.version shouldBe "18.6"
            database.transaction {
                execute(statement("create table users (id bigint primary key, email text not null unique)")).bind()
                execute(
                    statement("insert into users values (:id, :email)") {
                        long(name = "id", value = 1)
                        text(name = "email", value = "a@example.com")
                    },
                ).bind()
            } shouldBe Outcome.Success(1L)
            val emails = database.read {
                query(statement("select email from users order by id")) { row -> row["email", SqlType.Text] }.bind()
            }
            emails shouldBe Outcome.Success(listOf("a@example.com"))
            val duplicate = database.transaction {
                execute(statement("insert into users values (2, 'a@example.com')")).bind()
            }
            val failure = duplicate.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
            val answer = failure.shouldBeInstanceOf<DatabaseFailure.Server>()
            answer.condition shouldBe Condition.UniqueViolation
            answer.constraint shouldBe "users_email_key"
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("types a statement timeout and refuses a write inside a read") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val slow = database.transaction({
                statementTimeout = 100.milliseconds
                lockTimeout = 50.milliseconds
            }) {
                execute(statement("select pg_sleep(1)")).bind()
            }
            val timeout = slow.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
            timeout.shouldBeInstanceOf<DatabaseFailure.Timeout>().kind shouldBe TimeoutKind.Statement
            val nested = database.read { database.transaction { execute(statement("select 1")) } }
            val inner = nested.shouldBeInstanceOf<Outcome.Success<Outcome<Long, DatabaseFailure>>>().value
            inner shouldBe Outcome.Failure(DatabaseFailure.Incompatible(IncompatibleReason.WriteInRead))
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
