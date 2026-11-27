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

package com.davils.kostgres.migration

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Roles
import com.davils.kostgres.fixture.server.Servers
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val PRICE_COLUMN: String =
    "select count(*) as n from pg_attribute where attrelid = 'items'::regclass and attname = 'price'"

private val schemaOwner: Credentials = Credentials.Password(Roles.OWNER, SecretText.of(Roles.PASSWORD))

private const val CREATE_EVENTS: String = "create table events (id bigint primary key)"
private const val CREATE_DESCRIPTION: String = "create events"

private fun source(second: String = "alter table events add column body text"): MigrationSource = inMemory {
    sql(version = "1", description = CREATE_DESCRIPTION) { CREATE_EVENTS }
    sql(version = "2", description = "add body") { second }
}

private inline fun <reified F : MigrationFailure> Outcome<*, MigrationFailure>.refusedAs(): F {
    val failure = shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>().failure
    return failure.shouldBeInstanceOf<F>()
}

class MigratorIntegrationTest : FunSpec({
    val server = Servers.secured

    test("plans, applies and validates migrations held in memory") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        try {
            val migrator = database.migrator(source()) { this.owner = schemaOwner }
            val plan = checkNotNull(migrator.plan().getOrNull())
            plan.pending.map(Step::version) shouldBe listOf("1", "2")
            migrator.check() shouldBe Health.degraded(ReasonCode.StateMatched)
            val migrated = migrator.migrate().shouldBeInstanceOf<Outcome.Success<Migrated>>().value
            migrated.applied.map(Step::version) shouldBe listOf("1", "2")
            migrated.version shouldBe "2"
            migrator.migrate().getOrNull()?.applied shouldBe emptyList()
            migrator.validate() shouldBe Outcome.Success("2")
            migrator.version() shouldBe Outcome.Success("2")
            migrator.check() shouldBe Health.Up
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("refuses to migrate over a migration that changed after it was applied") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        try {
            database.migrator(source()) { this.owner = schemaOwner }.migrate()
            val changed = database.migrator(source(second = "alter table events add column other text")) {
                this.owner = schemaOwner
            }
            val refused = changed.migrate().shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>().failure
            refused
                .shouldBeInstanceOf<MigrationFailure.Drifted>()
                .drifts
                .single()
                .kind shouldBe DriftKind.Checksum
            changed.validate().shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>()
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("names a migration whose description changed or that the source lost") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        try {
            database.migrator(source()) { this.owner = schemaOwner }.migrate()
            val renamed = inMemory {
                sql(version = "1", description = CREATE_DESCRIPTION) { CREATE_EVENTS }
                sql(version = "2", description = "add the body") { "alter table events add column body text" }
            }
            val described = database.migrator(renamed) { this.owner = schemaOwner }
            val plan = described.plan().shouldBeInstanceOf<Outcome.Success<Plan>>().value
            plan.drifts.single().kind shouldBe DriftKind.Description
            described.check() shouldBe Health.down(ReasonCode.StateMatched)
            val shortened = inMemory {
                sql(version = "1", description = CREATE_DESCRIPTION) { CREATE_EVENTS }
            }
            val lost = database.migrator(shortened) { this.owner = schemaOwner }
            val lostPlan = lost.plan().shouldBeInstanceOf<Outcome.Success<Plan>>().value
            lostPlan.drifts
                .single()
                .kind shouldBe DriftKind.Missing
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("reports a refusal of the engine that no statement caused") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        try {
            val owned = database.migrator(source()) { this.owner = schemaOwner }
            val dedicated = database.sessions.dedicated(schemaOwner)
            dedicated.getOrNull()?.use { connection ->
                connection.createStatement().use { created -> created.execute("create table stray (id bigint)") }
            }
            owned
                .migrate()
                .refusedAs<MigrationFailure.Engine>()
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("reads exactly the named class path resources and reports a missing one") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        try {
            val loader = MigratorIntegrationTest::class.java.classLoader
            val listed = classpath(loader, listOf("db/V1__create_items.sql", "db/V2__add_price.sql"))
            val migrator = database.migrator(listed) { this.owner = schemaOwner }
            val migrated = migrator.migrate().getOrNull()
            migrated?.version shouldBe "2"
            val price = database.read {
                single(
                    statement(PRICE_COLUMN),
                ) { row ->
                    row["n", SqlType.Int8]
                }.bind()
            }
            price shouldBe Outcome.Success(1L)
            val missing = database.migrator(classpath(loader, listOf("db/V3__missing.sql"))).plan()
            missing
                .refusedAs<MigrationFailure.Source>()
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("migrates the schema of every tenant and reports a failed script as a failure of the database") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        try {
            val migrator = database.migrator(source()) {
                this.owner = schemaOwner
                isSchemaCreated = true
            }
            val migrated = migrator.migrateTenants(listOf("acme", "globex")).getOrNull()
            migrated?.keys shouldBe setOf("acme", "globex")
            val broken = database.migrator(
                inMemory { sql(version = "1", description = "broken") { "create tabel nonsense" } },
            ) {
                this.owner = schemaOwner
                schema = Identifier("broken")
                isSchemaCreated = true
            }
            val failure = broken.migrate().shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>().failure
            failure.shouldBeInstanceOf<MigrationFailure.Database>()
            broken.check() shouldBe Health.down(ReasonCode.CheckFailed)
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
