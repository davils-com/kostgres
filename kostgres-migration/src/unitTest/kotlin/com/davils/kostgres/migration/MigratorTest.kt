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

package com.davils.kostgres.migration

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.postgres
import com.davils.kostgres.migration.internal.SessionDataSource
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.InputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import javax.sql.DataSource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val SECRET: String = "secret"
private const val LOGIN_TIMEOUT: Int = 7
private val CREATE: MigrationSource = inMemory { sql(version = "1", description = "create") { "select 1" } }

private fun unreachable(scope: CoroutineScope, dispatcher: CoroutineDispatcher = Dispatchers.IO): Database =
    postgres(scope, dispatcher) {
        applicationName = "unit"
        endpoint {
            host = "127.0.0.1"
            port = Port(1)
            database = "orders"
        }
        tls { isDisabled = true }
        isPlaintextPasswordAllowed = true
        credentials("app", SecretText.of(SECRET))
    }

private inline fun <reified F : MigrationFailure> Outcome<*, MigrationFailure>.refusedAs(): F {
    val failure = shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>().failure
    return failure.shouldBeInstanceOf<F>()
}

class MigratorTest : FunSpec({
    context("a migrator without a server") {
        test("is up before it ran, fails on a database it cannot reach and is down then") {
            val database = unreachable(this)
            try {
                val migrator = database.migrator(CREATE)
                migrator.check() shouldBe Health.Up
                migrator.toString() shouldContain "Migrator("
                migrator.migrate().shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>()
                migrator.validate().shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>()
                migrator.version().shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>()
                migrator.plan().shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>()
                migrator.check() shouldBe Health.down(ReasonCode.CheckFailed)
                migrator.migrateTenants(listOf("acme")).shouldBeInstanceOf<Outcome.Failure<MigrationFailure>>()
            } finally {
                database.close()
            }
        }

        test("refuses a source that fails or names a version twice") {
            val database = unreachable(this)
            try {
                val silent = database.migrator(MigrationSource { throw IllegalStateException(null as String?) })
                silent.migrate().refusedAs<MigrationFailure.Source>()
                val failing = database.migrator(MigrationSource { error("the source is gone") })
                failing.migrate().refusedAs<MigrationFailure.Source>()
                val twice = MigrationSource { CREATE.migrations() + CREATE.migrations() }
                val repeated = database.migrator(twice)
                repeated.migrate().refusedAs<MigrationFailure.Source>()
            } finally {
                database.close()
            }
        }
    }

    context("the description of a migrator") {
        test("keeps every option and shows its table and schema") {
            val builder = MigratorBuilder()
            builder.table = Identifier("history")
            builder.schema = Identifier("app")
            builder.isSchemaCreated = true
            builder.owner = Credentials.Password("owner", SecretText.of(SECRET))
            builder.statementTimeout = 30.seconds
            builder.lockTimeout = 10.seconds
            val configuration = builder.build()
            configuration.toString() shouldBe "MigratorConfiguration(table=history, schema=app)"
            val defaults = MigratorBuilder().build()
            defaults.toString() shouldContain "schema="
        }

        test("refuses timeouts that are not positive, endless or out of order") {
            listOf(Duration.ZERO, Duration.INFINITE).forEach { timeout ->
                val builder = MigratorBuilder()
                builder.statementTimeout = timeout
                shouldThrow<ValidationException> { builder.build() }
            }
            val zero = MigratorBuilder()
            zero.lockTimeout = Duration.ZERO
            shouldThrow<ValidationException> { zero.build() }
            val longer = MigratorBuilder()
            longer.statementTimeout = 5.seconds
            longer.lockTimeout = 5.seconds
            shouldThrow<ValidationException> { longer.build() }
        }
    }

    context("names and scripts") {
        test("of the class path follow the pattern of Flyway and scripts stay below their limit") {
            val loader = MigratorTest::class.java.classLoader
            val traversing = listOf("../db/V1__init.sql", "/db/V1__init.sql", "db\\V1__init.sql", "db//V1__init.sql")
            (traversing + listOf("db/1__init.sql", "db/V1__init.txt", "db/V1-init.sql")).forEach { name ->
                shouldThrow<IllegalArgumentException> { classpath(loader, listOf(name)).migrations() }
            }
            shouldThrow<IllegalArgumentException> {
                Migration(version = "1", description = "huge", script = "x".repeat(LONGEST_SCRIPT + 1))
            }
            val endless = object : ClassLoader(null) {
                override fun getResourceAsStream(name: String): InputStream = object : InputStream() {
                    override fun read(): Int = 'x'.code
                }
            }
            shouldThrow<IllegalArgumentException> { classpath(endless, listOf("db/V1__huge.sql")).migrations() }
        }
    }

    context("the data source of a migration") {
        test("hands out sessions of the database and wraps only itself") {
            val database = unreachable(this)
            try {
                val source = SessionDataSource(database, Credentials.Certificate("app"))
                shouldThrow<SQLException> {
                    @Suppress("UnnamedParameterUse")
                    source.getConnection("app", SECRET)
                }
                val writer = PrintWriter(StringWriter())
                source.logWriter = writer
                source.logWriter shouldBe writer
                source.loginTimeout = LOGIN_TIMEOUT
                source.loginTimeout shouldBe LOGIN_TIMEOUT
                shouldThrow<SQLFeatureNotSupportedException> { source.parentLogger }
                source.unwrap(DataSource::class.java) shouldBe source
                shouldThrow<SQLException> { source.unwrap(String::class.java) }
                source.isWrapperFor(DataSource::class.java) shouldBe true
                source.isWrapperFor(String::class.java) shouldBe false
            } finally {
                database.close()
            }
        }
    }
})

private const val LONGEST_SCRIPT: Int = 16 * 1024 * 1024
