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
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.tenancy.TenancyMode
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Roles
import com.davils.kostgres.fixture.server.Servers
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val refusedRole: Outcome<ServerInfo, DatabaseFailure> =
    Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.PrivilegedRole))

class HandshakeIntegrationTest : FunSpec({
    val server = Servers.secured

    test("refuses a role that bypasses row level security while tenancy is on") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name) {
            credentials(Roles.PRIVILEGED, SecretText.of(Roles.PASSWORD))
            tenancy { mode = TenancyMode.Row }
        }
        try {
            database.connect() shouldBe refusedRole
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("refuses a role that may switch to a role that bypasses row level security") {
        val name = server.createDatabase()
        val escalator = "kostgres_escalator_$name"
        server.execute("create role $escalator login password '${Roles.PASSWORD}' nosuperuser nobypassrls")
        server.execute("grant ${Roles.PRIVILEGED} to $escalator with inherit false, set true")
        server.execute("grant connect on database $name to $escalator")
        val database = TestDatabases.secured(this, server, name) {
            credentials(escalator, SecretText.of(Roles.PASSWORD))
            tenancy { mode = TenancyMode.Schema }
        }
        try {
            database.connect() shouldBe refusedRole
        } finally {
            database.close()
            server.dropDatabase(name)
            server.execute("drop role $escalator")
        }
    }

    test("refuses a server that reads backslashes in string literals as escapes") {
        val name = server.createDatabase()
        server.execute("alter database $name set standard_conforming_strings = off")
        val database = TestDatabases.secured(this, server, name)
        try {
            val refused = DatabaseFailure.Unsupported(UnsupportedReason.NonStandardStrings)
            database.connect() shouldBe Outcome.Failure(refused)
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("refuses a primary that starts every transaction read-only") {
        val name = server.createDatabase()
        server.execute("alter database $name set default_transaction_read_only = on")
        val database = TestDatabases.secured(this, server, name)
        try {
            database.connect() shouldBe Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.ReadOnlyPrimary))
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
