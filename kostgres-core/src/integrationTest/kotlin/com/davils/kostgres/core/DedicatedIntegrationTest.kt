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

package com.davils.kostgres.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Roles
import com.davils.kostgres.fixture.server.Servers
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.sql.Connection
import java.sql.SQLException

private fun Connection.currentUser(): String = createStatement().use { statement ->
    statement.executeQuery("select current_user").use { rows ->
        rows.next()
        rows.getString(1)
    }
}

class DedicatedIntegrationTest : FunSpec({
    val server = Servers.secured

    test("opens a connection of its own through the sealed path, as the database or as another role") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val opened = database.sessions.dedicated()
            val own = opened.shouldBeInstanceOf<Outcome.Success<Connection>>().value
            own.use { connection -> connection.currentUser() shouldBe Roles.APPLICATION }
            val owner = Credentials.Password(Roles.OWNER, SecretText.of(Roles.PASSWORD))
            val openedAsOwner = database.sessions.dedicated(owner)
            val owned = openedAsOwner.shouldBeInstanceOf<Outcome.Success<Connection>>().value
            owned.use { connection -> connection.currentUser() shouldBe Roles.OWNER }
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("classifies a failure of the driver as the database does") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val refused = database.sessions.dedicated(Credentials.Password(Roles.OWNER, SecretText.of("wrong")))
            val failure = refused.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
            failure.shouldBeInstanceOf<DatabaseFailure.Server>().state.value shouldBe "28P01"
            database.sessions
                .failureOf(SQLException("gone", "08006"), Phase.Execute)
                .shouldBeInstanceOf<DatabaseFailure.Connection>()
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
