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

package com.davils.kostgres.core.tls

import com.davils.kollect.core.health.Health
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.ServerInfo
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Roles
import com.davils.kostgres.fixture.server.Servers
import com.davils.kostgres.testing.pki.TestPki
import com.davils.krypt.tls.NamedGroup
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf

private suspend fun Database.clientSerial(): String? {
    val asked = statement("select client_serial::text as serial from pg_stat_ssl where pid = pg_backend_pid()")
    return read { single(asked) { row -> row["serial", SqlType.Text] }.bind() }.getOrNull()
}

class TlsIntegrationTest : FunSpec({
    val server = Servers.secured

    test("logs in with a client certificate and hands over a new one after a rotation") {
        val name = server.createDatabase()
        val pki = TestPki.shared
        val context = pki.context(pki.client(Roles.CERTIFIED))
        val database = TestDatabases.secured(scope = this, server = server, database = name, context = context) {
            credentials = CredentialsProvider.of(Roles.CERTIFIED, null)
        }
        try {
            val before = database.clientSerial()
            before shouldNotBe null
            database.rotateTls(identities = listOf(pki.client(Roles.CERTIFIED))) shouldBe Outcome.Success(Unit)
            database.clientSerial() shouldNotBe before
            database.check() shouldBe Health.Up
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("refuses to rotate the TLS material of a database without TLS") {
        val plain = Servers.plain
        val name = plain.createDatabase()
        val database = TestDatabases.plain(this, plain, name)
        try {
            database.rotateTls() shouldBe Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.TlsDisabled))
        } finally {
            database.close()
            plain.dropDatabase(name)
        }
    }

    test("refuses a server without a hybrid group unless the context names a classical one") {
        val classical = Servers.classical
        val name = classical.createDatabase()
        val pki = TestPki.shared
        val strict = TestDatabases.secured(
            scope = this,
            server = classical,
            database = name,
            context = pki.context(),
        )
        val named = TestDatabases.secured(
            scope = this,
            server = classical,
            database = name,
            context = pki.context { namedGroups = listOf(NamedGroup.X25519MlKem768, NamedGroup.X25519) },
        )
        try {
            strict.connect().shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
            named.connect().shouldBeInstanceOf<Outcome.Success<ServerInfo>>()
        } finally {
            strict.close()
            named.close()
            classical.dropDatabase(name)
        }
    }
})
