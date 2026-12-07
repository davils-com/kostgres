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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.copy.CopyFormat
import com.davils.kostgres.core.copy.CopyStatement
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.tenancy.TenancyMode
import com.davils.kostgres.core.tenancy.TenantResolver
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.io.writeString
import java.math.BigDecimal
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val UUID: Uuid = Uuid.parse("0190f2a1-7c3e-7000-8000-000000000001")
private val AT: Instant = Instant.parse("2026-11-27T12:00:00Z")
private val DAY: LocalDate = LocalDate.parse("2026-11-27")
private val NOON: LocalDateTime = LocalDateTime.parse("2026-11-27T12:00")
private const val SERIALIZATION_FAILURE: String =
    """do $$ begin raise exception using errcode = '40001'; end $$"""
private val TEXT_ROWS: String = listOf("1\tfirst", "2\tsecond").joinToString(separator = "\n", postfix = "\n")
private val CSV_ROWS: String = listOf("id,body", "3,third").joinToString(separator = "\n", postfix = "\n")
private val BODIES: String = List(2) { "first\nsecond\nthird" }.joinToString(separator = "\n", postfix = "\n")
private const val SEVEN: Int = 7
private const val EIGHT: Long = 8
private const val HALF: Double = 1.5
private val EVENTS: QualifiedName = QualifiedName(Identifier("events"))

private const val CREATE_VALUES: String = "create table typed (t text, i integer, l bigint, f double precision, " +
    "n numeric, b boolean, y bytea, u uuid, z timestamptz, d date, s timestamp, j jsonb, ta text[], la bigint[], " +
    "ua uuid[])"
private const val INSERT_VALUES: String = "insert into typed values (:t, :i, :l, :f, :n, :b, :y, :u, :z, :d, :s, " +
    ":j, :ta, :la, :ua)"

private suspend fun Database.attemptsUntilSerialized(): Outcome<Int, DatabaseFailure> {
    var attempts = 0
    return transaction {
        attempts++
        val isFirst = attempts == 1
        if (isFirst) execute(statement(SERIALIZATION_FAILURE)).bind()
        attempts
    }
}

class TransactionFeaturesIntegrationTest : FunSpec({
    val server = Servers.secured

    test("binds and reads every type of a parameter") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val read = database.transaction {
                execute(statement(CREATE_VALUES)).bind()
                execute(
                    statement(INSERT_VALUES) {
                        text(name = "t", value = "text")
                        int(name = "i", value = SEVEN)
                        long(name = "l", value = EIGHT)
                        double(name = "f", value = HALF)
                        decimal(name = "n", value = BigDecimal("12.34"))
                        boolean(name = "b", value = true)
                        bytes(name = "y", value = byteArrayOf(1, 2))
                        uuid(name = "u", value = UUID)
                        instant(name = "z", value = AT)
                        date(name = "d", value = DAY)
                        dateTime(name = "s", value = NOON)
                        json(name = "j", value = """{"a": 1}""")
                        texts(name = "ta", value = listOf("a", "b"))
                        longs(name = "la", value = listOf(1, 2))
                        uuids(name = "ua", value = listOf(UUID))
                    },
                ).bind()
                single(statement("select * from typed")) { row ->
                    listOf(
                        row["t", SqlType.Text],
                        row["i", SqlType.Int4],
                        row["l", SqlType.Int8],
                        row["f", SqlType.Float8],
                        row["n", SqlType.Numeric],
                        row["b", SqlType.Bool],
                        row["y", SqlType.Bytea].toList(),
                        row["u", SqlType.Uuid],
                        row["z", SqlType.Timestamptz],
                        row["d", SqlType.Date],
                        row["s", SqlType.Timestamp],
                        row["j", SqlType.Jsonb],
                        row["ta", SqlType.TextArray],
                        row["la", SqlType.Int8Array],
                        row["ua", SqlType.UuidArray],
                    )
                }.bind()
            }
            read shouldBe Outcome.Success(
                listOf(
                    "text", SEVEN, EIGHT, HALF, BigDecimal("12.34"), true, listOf<Byte>(1, 2), UUID, AT,
                    DAY, NOON, """{"a": 1}""",
                    listOf("a", "b"), listOf(1L, 2L), listOf(UUID),
                ),
            )
            val nulls = database.read {
                single(statement("select null::text as t")) { row -> row.getOrNull("t", SqlType.Text) ?: "none" }.bind()
            }
            nulls shouldBe Outcome.Success("none")
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("rolls back a failed savepoint and keeps the work around it") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val kept = database.transaction {
                execute(statement("create table kept (id bigint primary key)")).bind()
                execute(statement("insert into kept values (1)")).bind()
                val failed = savepoint { execute(statement("insert into kept values (1)")).bind() }
                val inner = savepoint { execute(statement("insert into kept values (2)")).bind() }
                val ids = query(statement("select id from kept order by id")) { row -> row["id", SqlType.Int8] }
                Triple(first = failed, second = inner, third = ids.bind())
            }
            val (failed, inner, ids) = checkNotNull(kept.getOrNull())
            val failure = failed.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
            failure.shouldBeInstanceOf<DatabaseFailure.Server>().condition shouldBe Condition.UniqueViolation
            inner shouldBe Outcome.Success(1L)
            ids shouldBe listOf(1L, 2L)
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("copies rows in and out in text, CSV and binary") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val copied = database.transaction {
                execute(statement("create table events (id bigint, body text)")).bind()
                val text = Buffer().apply { writeString(TEXT_ROWS) }
                copyIn(CopyStatement(EVENTS), text).bind()
                val csv = Buffer().apply { writeString(CSV_ROWS) }
                copyIn(CopyStatement(EVENTS, format = CopyFormat.Csv(hasHeader = true)), csv).bind()
                val binary = Buffer()
                copyOut(CopyStatement(EVENTS, format = CopyFormat.Binary), binary).bind()
                copyIn(CopyStatement(EVENTS, format = CopyFormat.Binary), binary).bind()
                val out = Buffer()
                val columns = listOf(Identifier("body"))
                copyOut(CopyStatement(EVENTS, columns = columns, format = CopyFormat.Text), out).bind()
                out.readString()
            }
            copied shouldBe Outcome.Success(BODIES)
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("takes and tries advisory locks of a transaction") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val key = LockKey.of(namespace = 1, id = 2)
            val locked = database.transaction {
                lock(key).bind()
                lock(LockKey.of("shared"), LockMode.Shared).bind()
                tryLock(key).bind()
            }
            locked shouldBe Outcome.Success(true)
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("tries a transaction again after a serialization failure") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            database.attemptsUntilSerialized() shouldBe Outcome.Success(2)
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("sets the tenant of a transaction for row and schema tenancy") {
        val name = server.createDatabase()
        server.execute("create schema tenant_acme", database = name)
        val row = TestDatabases.secured(this, server, name) {
            tenancy {
                mode = TenancyMode.Row
                resolver = TenantResolver { "acme" }
            }
        }
        val schema = TestDatabases.secured(this, server, name) {
            tenancy {
                mode = TenancyMode.Schema
                resolver = TenantResolver { "acme" }
            }
        }
        val missing = TestDatabases.secured(this, server, name) {
            tenancy {
                mode = TenancyMode.Schema
                resolver = TenantResolver { "nobody" }
            }
        }
        val anonymous = TestDatabases.secured(this, server, name) {
            tenancy {
                mode = TenancyMode.Row
                resolver = TenantResolver { null }
            }
        }
        try {
            row.read {
                single(
                    statement("select current_setting('kostgres.tenant') as t"),
                ) { found -> found["t", SqlType.Text] }
                    .bind()
            } shouldBe Outcome.Success("acme")
            schema.read {
                single(statement("select current_setting('search_path') as p")) { found -> found["p", SqlType.Text] }
                    .bind()
            } shouldBe Outcome.Success(""""tenant_acme", "public"""")
            missing.read { "never" } shouldBe
                Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.TenantSchema))
            anonymous.read { "never" } shouldBe Outcome.Failure(DatabaseFailure.NoTenant)
        } finally {
            row.close()
            schema.close()
            missing.close()
            anonymous.close()
            server.dropDatabase(name)
        }
    }
})
