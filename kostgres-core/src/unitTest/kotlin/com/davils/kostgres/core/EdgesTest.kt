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

import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.testEventBus
import com.davils.kontinuity.bulkhead.bulkheadConfig
import com.davils.kontinuity.circuitbreaker.circuitBreakerConfig
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.size.DataSize
import com.davils.kore.core.validation.report.ValidationReport
import com.davils.kostgres.core.copy.CopyStatement
import com.davils.kostgres.core.endpoint.Host
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.FailureClass
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.failure.SqlState
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.fixture.DATABASE
import com.davils.kostgres.core.fixture.TlsContexts
import com.davils.kostgres.core.fixture.USER
import com.davils.kostgres.core.fixture.configured
import com.davils.kostgres.core.fixture.failedAs
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.JdbcFailures
import com.davils.kostgres.core.internal.statement.NamedSql
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.statement.batch
import com.davils.kostgres.core.tenancy.TenancyMode
import com.davils.kostgres.core.tenancy.TenantResolver
import com.davils.kostgres.core.transaction.Commit
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import java.sql.SQLException
import java.sql.SQLTransientConnectionException

private val EMPTY_REPORT: ValidationReport = DatabaseBuilder().validate()
private val OUTSIDE: List<Char> = listOf('`', '{', '/', ':', '@', '[', '~', ' ')

private fun refusedBy(configure: DatabaseBuilder.() -> Unit): Boolean {
    val builder = DatabaseBuilder()
    builder.applicationName = "unit"
    builder.tls { context = TlsContexts.client }
    builder.credentials(USER, SecretText.of("secret"))
    builder.configure()
    return !builder.validate().isValid
}

class EdgesTest : FunSpec({
    context("names") {
        test("refuse every character just outside their ranges") {
            OUTSIDE.forEach { character ->
                Identifier.parseOrNull("a$character") shouldBe null
                Identifier.parseOrNull("${character}a") shouldBe null
                Host.parseOrNull("a${character}b") shouldBe null
                SqlState.parseOrNull("2350$character") shouldBe null
                refusedBy {
                    name = "a$character"
                    endpoint { database = DATABASE }
                } shouldBe true
                refusedBy { endpoint { database = "${character}db" } } shouldBe true
            }
            Identifier.parseOrNull("_a9") shouldNotBe null
            Host.parseOrNull("a..b") shouldBe null
            Host.parseOrNull("a".repeat(LONG_LABEL) + ".b") shouldBe null
            Host.parseOrNull("") shouldBe null
            refusedBy { endpoint { database = "_Db9" } } shouldBe false
            NamedSql.parse("select :a_Z9, :b").names shouldBe listOf("a_Z9", "b")
            NamedSql.parse("x::y, :").names shouldBe emptyList()
        }

        test("of operations refuse characters outside their ranges") {
            scripted(this) { database ->
                OUTSIDE.forEach { character ->
                    database
                        .transaction(
                            options = { operation = "op$character" },
                        ) {}
                        .failedAs<DatabaseFailure.Invalid>()
                }
                database.transaction(options = { operation = "" }) {}.failedAs<DatabaseFailure.Invalid>()
                database.transaction(options = { operation = "a.b_c-9" }) { 1 } shouldBe Outcome.Success(1)
            }
        }

        test("of tenants refuse blank, too long or unschemable tenants") {
            listOf("", " ", "t".repeat(Limits.MAX_TENANT_LENGTH + 1)).forEach { tenant ->
                scripted(this, configure = {
                    tenancy {
                        mode = TenancyMode.Row
                        resolver = TenantResolver { tenant }
                    }
                }) { database -> database.transaction {} shouldBe Outcome.Failure(DatabaseFailure.NoTenant) }
            }
            val unschemable = listOf(
                "Acme" to "tenant_",
                "public" to "",
                "pg_catalog" to "",
                "information_schema" to "",
            )
            unschemable.forEach { (tenant, prefix) ->
                scripted(this, configure = {
                    tenancy {
                        mode = TenancyMode.Schema
                        schemaPrefix = prefix
                        resolver = TenantResolver { tenant }
                    }
                }) { database ->
                    database.transaction {} shouldBe
                        Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.TenantSchema))
                }
            }
        }
    }

    context("failures") {
        test("name themselves, classify themselves and are equal by their parts") {
            val failures = listOf(
                DatabaseFailure.Server(SqlState(UNIQUE)),
                DatabaseFailure.Connection(Phase.Execute),
                DatabaseFailure.Timeout(TimeoutKind.Socket, Phase.Commit),
                DatabaseFailure.Rejected(RejectionKind.Saturated),
                DatabaseFailure.Tls(),
                DatabaseFailure.Unsupported(UnsupportedReason.TlsDisabled),
                DatabaseFailure.Incompatible(IncompatibleReason.WriteInRead),
                DatabaseFailure.Invalid(EMPTY_REPORT),
                DatabaseFailure.NoReplica,
                DatabaseFailure.NoTenant,
                DatabaseFailure.ForeignTenant,
                DatabaseFailure.Closed,
            )
            failures.forEach { failure ->
                failure.message.isNotEmpty() shouldBe true
                failure.classification shouldNotBe null
            }
            val socket = DatabaseFailure.Timeout(TimeoutKind.Socket, Phase.Commit)
            socket.classification shouldBe Phase.Commit.classification
            DatabaseFailure.Invalid(EMPTY_REPORT) shouldBe DatabaseFailure.Invalid(EMPTY_REPORT)
            DatabaseFailure.Invalid(EMPTY_REPORT).hashCode() shouldBe
                DatabaseFailure.Invalid(EMPTY_REPORT).hashCode()
            DatabaseFailure.Invalid(EMPTY_REPORT).equals(DatabaseFailure.Closed) shouldBe false
            val connection = DatabaseFailure.Connection(Phase.Execute)
            connection.hashCode() shouldBe DatabaseFailure.Connection(Phase.Execute).hashCode()
            DatabaseFailure.Tls().hashCode() shouldBe DatabaseFailure.Tls(null).hashCode()
            DatabaseFailure.Closed.classification shouldBe FailureClass.Permanent
        }

        test("of the driver read their causes and the cause of a timed-out borrow") {
            val wrapped = SQLException("outer", "XX000", SQLException("inner", UNIQUE))
            JdbcFailures.of(wrapped).shouldBeInstanceOf<DriverFailure.Answered>()
            val timedOut = SQLTransientConnectionException(TIMED_OUT)
            JdbcFailures.ofBorrow(timedOut) shouldBe DriverFailure.TimedOut(TIMED_OUT)
            val caused = SQLTransientConnectionException(TIMED_OUT, SQLException("refused", "28000"))
            JdbcFailures.ofBorrow(caused).shouldBeInstanceOf<DriverFailure.Answered>()
            val unnamed = SQLException(null, UNIQUE, RuntimeException("why"))
            JdbcFailures.of(unnamed).shouldBeInstanceOf<DriverFailure.Answered>()
        }
    }

    context("configurations") {
        test("show their options and refuse an empty result buffer and blocks declared twice") {
            val scope = CoroutineScope(Job())
            val telemetry = configured {
                telemetry {
                    meters = meterRegistry()
                    events = testEventBus(scope)
                }
            }.telemetry
            telemetry.toString() shouldContain "meters=true"
            configured().telemetry.toString() shouldContain "meters=false"
            val resilience = configured {
                resilience {
                    circuitBreaker = circuitBreakerConfig {}
                    bulkhead = bulkheadConfig {}
                }
            }.resilience
            resilience.toString() shouldContain "circuitBreaker=true"
            configured().resilience.toString() shouldContain "bulkhead=false"
            configured().connection.toString() shouldContain "connectTimeout="
            refusedBy {
                endpoint { database = DATABASE }
                connection { maxResultBuffer = DataSize.ZERO }
            } shouldBe true
            refusedBy {
                endpoint { database = DATABASE }
                resilience {}
                resilience {}
            } shouldBe true
            refusedBy {
                endpoint { database = DATABASE }
                telemetry {}
                telemetry {}
            } shouldBe true
            scope.cancel()
        }
    }

    context("values") {
        test("of copies, batches, names and commits keep their rules") {
            val table = QualifiedName(schema = null, name = Identifier("t"))
            val column = Identifier("c")
            shouldThrow<IllegalArgumentException> { CopyStatement(table, listOf(column, column)) }
            val many = List(Limits.MAX_COPY_COLUMNS + 1) { index -> Identifier("c$index") }
            shouldThrow<IllegalArgumentException> { CopyStatement(table, many) }
            shouldThrow<IllegalArgumentException> {
                batch("insert into t values (:v)") { repeat(Limits.MAX_BATCH_SIZE + 1) { add { long("v", 1) } } }
            }
            table shouldBe QualifiedName(schema = null, name = Identifier("t"))
            table shouldNotBe QualifiedName(schema = Identifier("s"), name = Identifier("t"))
            table shouldNotBe QualifiedName(schema = null, name = Identifier("u"))
            table.equals("t") shouldBe false
            Commit(1, position = null).hashCode() shouldBe Commit(1, position = null).hashCode()
            Commit(1, Position.parseOrNull("0/1")) shouldNotBe Commit(1, position = null)
        }
    }
})

private const val LONG_LABEL: Int = 64
private const val UNIQUE: String = "23505"
private const val TIMED_OUT: String = "timed out"
