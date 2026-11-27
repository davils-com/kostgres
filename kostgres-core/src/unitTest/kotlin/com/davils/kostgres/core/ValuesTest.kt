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

import com.davils.kore.core.size.bytes
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.FailureClass
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.SqlState
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.fixture.DATABASE
import com.davils.kostgres.core.fixture.TlsContexts
import com.davils.kostgres.core.fixture.USER
import com.davils.kostgres.core.fixture.fakeRows
import com.davils.kostgres.core.fixture.proxyOf
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverProperties
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.node.NodeStatus
import com.davils.kostgres.core.internal.statement.NamedSql
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.testing.pki.TestPki
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.sql.PreparedStatement
import java.sql.Types
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import java.sql.Array as JdbcArray

private const val COLUMN: String = "c"
private const val SSL_MODE: String = "sslmode"
private val NULLABLE: List<SqlType<*>> = listOf(
    SqlType.Int4,
    SqlType.Int8,
    SqlType.Float8,
    SqlType.Bool,
    SqlType.Uuid,
    SqlType.Timestamptz,
    SqlType.Date,
    SqlType.Timestamp,
    SqlType.TextArray,
    SqlType.Int8Array,
    SqlType.UuidArray,
)

private fun nullRow() = fakeRows(listOf(mapOf(COLUMN to null))).also { rows -> rows.next() }

private fun arrayOf(vararg elements: Any?): JdbcArray =
    proxyOf(JdbcArray::class.java, mapOf("getArray" to { _ -> elements }))

class ValuesTest : FunSpec({
    context("an SQL type") {
        test("reads NULL as null and binds null as NULL of its JDBC type") {
            NULLABLE.forEach { type -> type.read(nullRow(), COLUMN) shouldBe null }
            val nulls = mutableListOf<Int>()
            val statement = proxyOf(
                PreparedStatement::class.java,
                mapOf("setNull" to { arguments -> nulls += arguments[1] as? Int ?: 0 }),
            )
            SqlType.Int8.bind(statement, index = 1, value = null)
            nulls shouldContainExactly listOf(Types.BIGINT)
            SqlType.Int8.toString() shouldBe "bigint"
        }

        test("reads an array and refuses one that holds NULL") {
            val rows = fakeRows(listOf(mapOf(COLUMN to arrayOf("a", "b")))).also { found -> found.next() }
            SqlType.TextArray.read(rows, COLUMN) shouldBe listOf("a", "b")
            val holed = fakeRows(listOf(mapOf(COLUMN to arrayOf("a", null)))).also { found -> found.next() }
            shouldThrow<IllegalStateException> { SqlType.TextArray.read(holed, COLUMN) }
        }
    }

    context("named SQL") {
        test("skips comments and casts and reads names of every case") {
            val source = "select 1 - 2 / 3, x::text, :Camel_9 -- :hidden\n/* :also */ from t where a = :b"
            val parsed = NamedSql.parse(source)
            parsed.names shouldBe listOf("Camel_9", "b")
            NamedSql.parse(":first, a ::text").names shouldBe listOf("first")
        }
    }

    context("the properties of the driver") {
        test("name the schema, the result buffer and a TLS mode without hostname verification") {
            val builder = DatabaseBuilder()
            builder.applicationName = "unit"
            builder.endpoint {
                database = DATABASE
                schema = Identifier("app")
            }
            builder.tls { context = TlsContexts.client }
            builder.credentials(USER, SecretText.of("p"))
            builder.connection { maxResultBuffer = 1_048_576.bytes }
            val properties = DriverProperties.of(builder.build())
            properties shouldContain ("currentSchema" to "app")
            properties shouldContain ("maxResultBuffer" to "1048576")
            properties shouldContain (SSL_MODE to "verify-full")
            val lenientBuilder = DatabaseBuilder()
            lenientBuilder.applicationName = "unit"
            lenientBuilder.endpoint { database = DATABASE }
            lenientBuilder.tls { context = TestPki.shared.context { isHostnameVerified = false } }
            lenientBuilder.credentials(USER, SecretText.of("p"))
            val lenient = DriverProperties.of(lenientBuilder.build())
            lenient shouldContain (SSL_MODE to "require")
        }
    }

    context("an SQLSTATE") {
        test("is five digits or upper-case letters and classifies by its class when unknown") {
            shouldThrow<IllegalArgumentException> { SqlState("2350a") }
            shouldThrow<IllegalArgumentException> { SqlState("235") }
            SqlState.parseOrNull("23_05") shouldBe null
            SqlState.parseOrNull("x") shouldBe null
            SqlState("08ZZZ").condition shouldBe Condition.Unknown
            SqlState("08ZZZ").classification shouldBe SqlState("08000").sqlClass.classification
        }
    }

    context("credentials") {
        test("refuse an empty, a controlled or a too long user and hash by user and expiry") {
            val secret = SecretText.of("p")
            listOf("", "a\nb", "a".repeat(LONG_USER)).forEach { user ->
                shouldThrow<IllegalArgumentException> { Credentials.Password(user, secret) }
                shouldThrow<IllegalArgumentException> { Credentials.Token(user, secret, Instant.fromEpochSeconds(1)) }
                shouldThrow<IllegalArgumentException> { Credentials.Certificate(user) }
            }
            val expiring = Credentials.Password("app", secret, expiresAt = Instant.fromEpochSeconds(1))
            val same = Credentials.Password("app", secret, expiresAt = Instant.fromEpochSeconds(1))
            expiring.hashCode() shouldBe same.hashCode()
            expiring shouldNotBe Credentials.Password("app", secret)
        }
    }

    context("a position") {
        test("refuses text that is not two hexadecimal parts") {
            val refused = listOf("1/2/3", "x/1", "/1", "1/", "123456789/1", "1")
            refused.forEach { text -> Position.parseOrNull(text) shouldBe null }
            Position.parseOrNull("A/1F") shouldNotBe null
        }
    }

    context("the status of a node") {
        test("shows what it knows and what it does not") {
            NodeStatus().toString() shouldBe
                "NodeStatus(isReachable=true, isReplica=false, replayed=unknown, lag=unknown, delay=unknown, isChecked=false)"
            val known = NodeStatus(
                isReplica = true,
                replayed = Position.parseOrNull("0/1"),
                lag = 1,
                delay = 1.seconds,
                isChecked = true,
            )
            known.toString() shouldBe
                "NodeStatus(isReachable=true, isReplica=true, replayed=0/1, lag=1, delay=1s, isChecked=true)"
        }
    }

    context("the classifier of failures") {
        test("turns every failure of the driver into a failure of the database") {
            val classifier = FailureClassifier(isDiagnosticsEnabled = true, socketTimeout = 5.seconds)
            classifier.classify(DriverFailure.Insecure("bad"), Phase.Connect) shouldBe DatabaseFailure.Tls("bad")
            classifier.classify(DriverFailure.TimedOut(null), Phase.Execute) shouldBe
                DatabaseFailure.Timeout(TimeoutKind.Socket, Phase.Execute, 5.seconds)
            classifier.classify(DriverFailure.Answered(state = "bad"), Phase.Execute) shouldBe
                DatabaseFailure.Connection(Phase.Execute, null)
            val canceled = DriverFailure.Answered(state = "57014")
            val cancelled = classifier.classify(failure = canceled, phase = Phase.Execute, isCancelled = true)
            cancelled.classification shouldNotBe FailureClass.Transient
            val quiet = FailureClassifier(isDiagnosticsEnabled = false, socketTimeout = 5.seconds)
            quiet.classify(DriverFailure.Insecure("bad"), Phase.Connect) shouldBe DatabaseFailure.Tls(null)
            classifier.classify(DriverFailure.Insecure(null), Phase.Connect) shouldBe DatabaseFailure.Tls(null)
        }
    }
})

private const val LONG_USER: Int = 64
