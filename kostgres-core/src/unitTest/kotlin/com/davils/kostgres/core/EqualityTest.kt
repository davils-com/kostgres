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

import com.davils.konnect.core.port.Port
import com.davils.kostgres.core.copy.CopyFormat
import com.davils.kostgres.core.copy.CopyStatement
import com.davils.kostgres.core.copy.CsvDelimiter
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.endpoint.Host
import com.davils.kostgres.core.endpoint.ServerAddress
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.failure.SqlState
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.fixture.checkEquality
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.telemetry.DatabaseEvent
import com.davils.kostgres.core.transaction.Commit
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val DB: String = "orders"
private const val BY_PARTS: String = "are equal by their parts"
private const val OTHER: String = "other"
private const val NODE: String = "primary"
private val STATE: SqlState = checkNotNull(SqlState.parseOrNull("23505"))
private val OTHER_STATE: SqlState = checkNotNull(SqlState.parseOrNull("40001"))
private val FAILURE: DatabaseFailure = DatabaseFailure.Closed
private val SECRET: SecretText = SecretText.of("secret")
private val EXPIRY: Instant = Instant.fromEpochSeconds(1_900_000_000)
private val TABLE: Identifier = Identifier("events")
private val EVENTS: QualifiedName = QualifiedName(name = TABLE)
private val OTHER_TABLE: QualifiedName = QualifiedName(name = Identifier("x"))

private fun server(
    state: SqlState = STATE,
    constraint: String? = "c",
    table: String? = "t",
    column: String? = "k",
    diagnostic: String? = "d",
): DatabaseFailure.Server = DatabaseFailure.Server(
    state = state,
    constraint = constraint,
    table = table,
    column = column,
    diagnostic = diagnostic,
)

class EqualityTest : FunSpec({
    context("the failures") {
        test(BY_PARTS) {
            checkEquality(
                { server() },
                server(state = OTHER_STATE),
                server(constraint = null),
                server(table = null),
                server(column = null),
                server(diagnostic = null),
            )
            checkEquality(
                { DatabaseFailure.Connection(phase = Phase.Commit, diagnostic = "d") },
                DatabaseFailure.Connection(phase = Phase.Execute, diagnostic = "d"),
                DatabaseFailure.Connection(phase = Phase.Commit),
            )
            checkEquality(
                { DatabaseFailure.Timeout(kind = TimeoutKind.Lock, phase = Phase.Execute, limit = 1.seconds) },
                DatabaseFailure.Timeout(kind = TimeoutKind.Statement, phase = Phase.Execute, limit = 1.seconds),
                DatabaseFailure.Timeout(kind = TimeoutKind.Lock, phase = Phase.Commit, limit = 1.seconds),
                DatabaseFailure.Timeout(kind = TimeoutKind.Lock, phase = Phase.Execute),
            )
            checkEquality(
                { DatabaseFailure.Rejected(RejectionKind.CircuitOpen) },
                DatabaseFailure.Rejected(RejectionKind.Saturated),
            )
            checkEquality({ DatabaseFailure.Tls("d") }, DatabaseFailure.Tls())
            checkEquality(
                { DatabaseFailure.Unsupported(UnsupportedReason.ServerVersion) },
                DatabaseFailure.Unsupported(UnsupportedReason.ServerEncoding),
            )
            checkEquality(
                { DatabaseFailure.Incompatible(IncompatibleReason.Ended) },
                DatabaseFailure.Incompatible(IncompatibleReason.WriteInRead),
            )
            checkEquality({ DatabaseFailure.NoReplica }, DatabaseFailure.NoTenant)
            checkEquality({ DatabaseFailure.ForeignTenant }, DatabaseFailure.Closed)
        }
    }

    context("the events") {
        test(BY_PARTS) {
            checkEquality(
                { DatabaseEvent.Connected(database = DB, node = NODE, serverVersion = "18") },
                DatabaseEvent.Connected(database = OTHER, node = NODE, serverVersion = "18"),
                DatabaseEvent.Connected(database = DB, node = OTHER, serverVersion = "18"),
                DatabaseEvent.Connected(database = DB, node = NODE, serverVersion = "19"),
            )
            checkEquality(
                { DatabaseEvent.ConnectFailed(database = DB, node = NODE, failure = FAILURE) },
                DatabaseEvent.ConnectFailed(database = OTHER, node = NODE, failure = FAILURE),
                DatabaseEvent.ConnectFailed(database = DB, node = OTHER, failure = FAILURE),
                DatabaseEvent.ConnectFailed(database = DB, node = NODE, failure = DatabaseFailure.NoTenant),
            )
            checkEquality(
                { DatabaseEvent.ConnectionDiscarded(database = DB, node = NODE, failure = FAILURE) },
                DatabaseEvent.ConnectionDiscarded(database = OTHER, node = NODE, failure = FAILURE),
                DatabaseEvent.ConnectionDiscarded(database = DB, node = OTHER, failure = FAILURE),
                DatabaseEvent.ConnectionDiscarded(database = DB, node = NODE, failure = null),
            )
            checkEquality(
                { DatabaseEvent.CredentialsRotated(database = DB, isRefused = true) },
                DatabaseEvent.CredentialsRotated(database = OTHER, isRefused = true),
                DatabaseEvent.CredentialsRotated(database = DB, isRefused = false),
            )
            checkEquality(
                { DatabaseEvent.ReplicaChanged(database = DB, node = NODE, isServing = true) },
                DatabaseEvent.ReplicaChanged(database = OTHER, node = NODE, isServing = true),
                DatabaseEvent.ReplicaChanged(database = DB, node = OTHER, isServing = true),
                DatabaseEvent.ReplicaChanged(database = DB, node = NODE, isServing = false),
            )
            checkEquality(
                { DatabaseEvent.LeadershipChanged(database = DB, election = "1", isLeading = true) },
                DatabaseEvent.LeadershipChanged(database = OTHER, election = "1", isLeading = true),
                DatabaseEvent.LeadershipChanged(database = DB, election = "2", isLeading = true),
                DatabaseEvent.LeadershipChanged(database = DB, election = "1", isLeading = false),
            )
            checkEquality(
                { DatabaseEvent.SlowTransaction(database = DB, operation = "op", duration = 1.seconds) },
                DatabaseEvent.SlowTransaction(database = OTHER, operation = "op", duration = 1.seconds),
                DatabaseEvent.SlowTransaction(database = DB, operation = OTHER, duration = 1.seconds),
                DatabaseEvent.SlowTransaction(database = DB, operation = "op", duration = 2.seconds),
            )
            checkEquality({ DatabaseEvent.TlsRotated(DB) }, DatabaseEvent.TlsRotated(OTHER))
            checkEquality({ DatabaseEvent.Closed(DB) }, DatabaseEvent.Closed(OTHER))
        }
    }

    context("the values") {
        test(BY_PARTS) {
            checkEquality({ ServerInfo("18.6") }, ServerInfo("18.7"))
            checkEquality(
                { Commit(value = 1, position = Position(1)) },
                Commit(value = 2, position = Position(1)),
                Commit(value = 1, position = null),
            )
            checkEquality(
                { ServerAddress(host = Host.parse("db"), port = Port(1)) },
                ServerAddress(host = Host.parse("db2"), port = Port(1)),
                ServerAddress(host = Host.parse("db"), port = Port(2)),
            )
            checkEquality({ Host.parse("db") }, Host.parse("10.0.0.1"))
            checkEquality({ Host.parse("10.0.0.1") }, Host.parse("10.0.0.2"))
            checkEquality(
                { QualifiedName(schema = Identifier("a"), name = TABLE) },
                QualifiedName(schema = Identifier("b"), name = TABLE),
                QualifiedName(schema = Identifier("a"), name = Identifier("x")),
                QualifiedName(name = TABLE),
            )
            checkEquality(
                { CopyFormat.Csv(hasHeader = true, delimiter = CsvDelimiter.Tab) },
                CopyFormat.Csv(hasHeader = false, delimiter = CsvDelimiter.Tab),
                CopyFormat.Csv(hasHeader = true, delimiter = CsvDelimiter.Semicolon),
                CopyFormat.Text,
            )
            checkEquality(
                {
                    CopyStatement(
                        table = EVENTS,
                        columns = listOf(TABLE),
                        format = CopyFormat.Binary,
                    )
                },
                CopyStatement(
                    table = OTHER_TABLE,
                    columns = listOf(TABLE),
                    format = CopyFormat.Binary,
                ),
                CopyStatement(table = EVENTS, columns = emptyList(), format = CopyFormat.Binary),
                CopyStatement(table = EVENTS, columns = listOf(TABLE), format = CopyFormat.Text),
            )
            checkEquality(
                { Credentials.Password(user = "app", password = SECRET, expiresAt = EXPIRY) },
                Credentials.Password(user = OTHER, password = SECRET, expiresAt = EXPIRY),
                Credentials.Password(user = "app", password = SecretText.of("x"), expiresAt = EXPIRY),
                Credentials.Password(user = "app", password = SECRET),
            )
            checkEquality(
                { Credentials.Token(user = "app", token = SECRET, expiresAt = EXPIRY) },
                Credentials.Token(user = OTHER, token = SECRET, expiresAt = EXPIRY),
                Credentials.Token(user = "app", token = SecretText.of("x"), expiresAt = EXPIRY),
                Credentials.Token(user = "app", token = SECRET, expiresAt = Instant.DISTANT_FUTURE),
            )
            checkEquality({ Credentials.Certificate("app") }, Credentials.Certificate(OTHER))
        }
    }
})
