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

package com.davils.kostgres.core.internal

import com.davils.konnect.core.port.Port
import com.davils.kore.core.budget.Deadline
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.size.DataSize
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.DatabaseConfiguration
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.endpoint.Host
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.failure.SqlClass
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.fixture.FakeAnswer
import com.davils.kostgres.core.fixture.OpeningConnector
import com.davils.kostgres.core.fixture.RecordingObserver
import com.davils.kostgres.core.fixture.ScriptedPool
import com.davils.kostgres.core.fixture.ScriptedSession
import com.davils.kostgres.core.fixture.USER
import com.davils.kostgres.core.fixture.configured
import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.internal.connector.Observed
import com.davils.kostgres.core.internal.connector.SealedDataSource
import com.davils.kostgres.core.internal.credentials.CredentialsCache
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.resilience.RetryPolicy
import com.davils.kostgres.core.internal.session.SessionBegin
import com.davils.kostgres.core.internal.statement.NamedSql
import com.davils.kostgres.core.internal.transaction.TransactionState
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Commit
import com.davils.kostgres.core.transaction.Isolation
import com.davils.kostgres.testing.pki.TestPki
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import java.io.PrintWriter
import java.io.StringWriter
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import javax.sql.DataSource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val LONG_APPLICATION: Int = 40
private const val PASSWORD: String = "ignored"
private const val LONGEST_OPERATION: Int = 32

class RemainingTest : FunSpec({
    context("the retry policy") {
        test("blames the server only for faults of the server") {
            RetryPolicy.isServerFault(DatabaseFailure.Rejected(RejectionKind.Saturated)) shouldBe false
            RetryPolicy.isServerFault(DatabaseFailure.Unsupported(UnsupportedReason.TlsDisabled)) shouldBe false
            RetryPolicy.isServerFault(DatabaseFailure.Incompatible(IncompatibleReason.WriteInRead)) shouldBe false
            RetryPolicy.isServerFault(DatabaseFailure.Tls()) shouldBe true
            SqlClass.of("ZZ") shouldBe SqlClass.Unknown
        }
    }

    context("the sealed data source") {
        test("needs usable credentials, reports the version it opened and wraps only itself") {
            val observer = RecordingObserver()
            val credentials = CredentialsCache(
                provider = CredentialsProvider.of(USER, SecretText.of("p")),
                refreshAhead = 1.seconds,
                clock = Clock.System,
                onRotated = {},
            )
            var version: String? = null
            val source = SealedDataSource(
                connector = OpeningConnector,
                credentials = credentials,
                observed = Observed(
                    node = "primary",
                    observer = observer,
                    timeSource = TimeSource.Monotonic,
                ) { version },
            )
            shouldThrow<SQLException> { source.connection }
            source.failures.value.sequence shouldBe 1
            credentials.current()
            source.connection
            version = "18.1"
            @Suppress("UnnamedParameterUse")
            source.getConnection(USER, PASSWORD)
            observer.versions shouldContainExactly listOf("", "18.1")
            source.unwrap(DataSource::class.java) shouldBe source
            shouldThrow<SQLException> { source.unwrap(String::class.java) }
            source.isWrapperFor(DataSource::class.java) shouldBe true
            source.isWrapperFor(String::class.java) shouldBe false
            val writer = PrintWriter(StringWriter())
            source.logWriter = writer
            source.logWriter shouldBe writer
            shouldThrow<SQLFeatureNotSupportedException> { source.parentLogger }
        }
    }

    context("small values") {
        test("keep their rules") {
            SessionBegin(
                Isolation.ReadCommitted,
                isReadOnly = true,
                settings = emptyMap(),
            ).sql shouldContain "read only"
            val state = TransactionState()
            state.poison()
            state.poison()
            state.isPoisoned shouldBe true
            Host.parseOrNull("a.".repeat(Limits.MAX_HOST_LENGTH)) shouldBe null
            Commit(1, Position.parseOrNull("0/1")).hashCode() shouldBe Commit(1, Position.parseOrNull("0/1")).hashCode()
            val password = Credentials.Password(USER, SecretText.of("p"))
            password.hashCode() shouldBe Credentials.Password(USER, SecretText.of("p")).hashCode()
            configured { pool { leakDetection = 3.seconds } }.pool.toString() shouldContain "leakDetection=3s"
            val buffered = configured { connection { maxResultBuffer = DataSize(1) } }
            buffered.connection.toString() shouldContain "maxResultBuffer"
            configured { tenancy { schemaPrefix = "" } }.tenancy.schemaPrefix shouldBe ""
            NamedSql.parse("select :a -").names shouldBe listOf("a")
            NamedSql.parse("select :a /").names shouldBe listOf("a")
            NamedSql.parse("select :`a, :{b, :@c, :[d").names shouldBe emptyList()
        }

        test("of an unvalidated configuration refuse their endpoint and credentials") {
            val unvalidated = DatabaseConfiguration(DatabaseBuilder())
            shouldThrow<IllegalStateException> { unvalidated.endpoint }
            shouldThrow<IllegalStateException> { unvalidated.credentials }
            unvalidated.toString() shouldContain "endpoint="
            val builder = DatabaseBuilder()
            builder.name = "{db"
            builder.validate().isValid shouldBe false
            val endpoint = DatabaseBuilder()
            endpoint.endpoint {
                database = "db"
                port = Port(0)
            }
            endpoint.validate().isValid shouldBe false
        }
    }

    context("a scripted database") {
        test("labels sessions within the longest application name and honours a far deadline") {
            scripted(this, configure = { applicationName = "a".repeat(LONG_APPLICATION) }) { database ->
                val long = "o".repeat(LONGEST_OPERATION)
                database.transaction(options = { operation = long }) { 1 } shouldBe Outcome.Success(1)
                database.transaction(
                    options = { deadline = Deadline.after(10.seconds) },
                ) { 1 } shouldBe Outcome.Success(1)
            }
        }

        test("reads no lock from an empty answer and refuses a null column") {
            val session = ScriptedSession(connection = fakeConnection { FakeAnswer() })
            scripted(this, primary = ScriptedPool { session }) { database ->
                database.transaction { tryLock(LockKey.of("jobs")).bind() } shouldBe Outcome.Success(false)
            }
            val nulls = ScriptedSession(connection = fakeConnection { FakeAnswer(rows = listOf(mapOf("id" to null))) })
            scripted(this, primary = ScriptedPool { nulls }) { database ->
                shouldThrow<IllegalStateException> {
                    database.read { query(statement("select id")) { row -> row["id", SqlType.Int8] } }
                }
            }
        }

        test("keeps the pool of a read whose commit the read-only server refused and rotates TLS only while open") {
            val pool = ScriptedPool {
                ScriptedSession(commit = ScriptedSession.failed(DriverFailure.Answered(state = "25006")))
            }
            scripted(this, primary = pool) { database ->
                database.read(options = { isRetried = false }) { 1 } shouldNotBe Outcome.Success(2)
                pool.retired.get() shouldBe 0
            }
            scripted(this, context = TestPki.shared.context()) { database ->
                database.close()
                database.rotateTls() shouldBe Outcome.Failure(DatabaseFailure.Closed)
            }
        }
    }
})
