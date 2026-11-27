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

package com.davils.kostgres.core.failure

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.report.ValidationReport
import kotlin.time.Duration

private const val HASH_FACTOR: Int = 31

/**
 * Why work on the database failed, as the value of a failed `Outcome`.
 *
 * A failure never carries a secret, a parameter value or a payload. The text of a server message is only kept in
 * [Server.diagnostic], [Connection.diagnostic] and [Tls.diagnostic] when the application switched the diagnostics of
 * the database on, and then escaped through [SafeText].
 *
 * @since 1.0.0
 */
public sealed interface DatabaseFailure {
    /**
     * What the failure says about trying the same work again.
     *
     * @since 1.0.0
     */
    public val classification: FailureClass

    /**
     * A constant description of the failure, safe to show and to log.
     *
     * @since 1.0.0
     */
    public val message: String

    /**
     * The server answered with an error.
     *
     * @property state the SQLSTATE of the answer.
     * @property constraint the constraint the answer names, such as the unique constraint that was violated.
     * @property table the table the answer names.
     * @property column the column the answer names.
     * @property diagnostic the message of the server, escaped, or `null` unless the diagnostics are on.
     * @since 1.0.0
     */
    public class Server(
        public val state: SqlState,
        public val constraint: String? = null,
        public val table: String? = null,
        public val column: String? = null,
        public val diagnostic: String? = null,
    ) : DatabaseFailure {
        /**
         * The condition of [state].
         *
         * @since 1.0.0
         */
        public val condition: Condition get() = state.condition

        override val classification: FailureClass get() = state.classification

        override val message: String get() = "The server answered with an error"

        override fun equals(other: Any?): Boolean = other is Server &&
            other.state == state &&
            other.constraint == constraint &&
            other.table == table &&
            other.column == column &&
            other.diagnostic == diagnostic

        override fun hashCode(): Int = listOf(state, constraint, table, column, diagnostic).hashCode()

        override fun toString(): String {
            val named = listOfNotNull(
                constraint?.let { found -> "constraint=${SafeText.quoted(found)}" },
                table?.let { found -> "table=${SafeText.quoted(found)}" },
                column?.let { found -> "column=${SafeText.quoted(found)}" },
            )
            val details = (listOf("state=$state", "condition=$condition") + named).joinToString()
            return "Server($details)"
        }
    }

    /**
     * The connection could not be opened, or it broke.
     *
     * @property phase where the connection failed; a break during [Phase.Commit] leaves the outcome unknown.
     * @property diagnostic what the driver reported, escaped, or `null` unless the diagnostics are on.
     * @since 1.0.0
     */
    public class Connection(public val phase: Phase, public val diagnostic: String? = null) : DatabaseFailure {
        override val classification: FailureClass get() = phase.classification

        override val message: String get() = "The connection to the server failed"

        override fun equals(other: Any?): Boolean =
            other is Connection && other.phase == phase && other.diagnostic == diagnostic

        override fun hashCode(): Int = phase.hashCode() * HASH_FACTOR + diagnostic.hashCode()

        override fun toString(): String = "Connection(phase=$phase)"
    }

    /**
     * A limit ran out.
     *
     * @property kind which limit ran out.
     * @property phase where it ran out.
     * @property limit the limit, when Kostgres knows it.
     * @since 1.0.0
     */
    public class Timeout(public val kind: TimeoutKind, public val phase: Phase, public val limit: Duration? = null) :
        DatabaseFailure {
        override val classification: FailureClass
            get() {
                if (kind == TimeoutKind.Socket) return phase.classification
                return kind.classification
            }

        override val message: String get() = "A limit of the database ran out"

        override fun equals(other: Any?): Boolean =
            other is Timeout && other.kind == kind && other.phase == phase && other.limit == limit

        override fun hashCode(): Int = listOf(kind, phase, limit).hashCode()

        override fun toString(): String = "Timeout(kind=$kind, phase=$phase, limit=${limit ?: "none"})"
    }

    /**
     * Kostgres refused the call before it reached the server.
     *
     * @property kind why it refused the call.
     * @since 1.0.0
     */
    public class Rejected(public val kind: RejectionKind) : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Transient

        override val message: String get() = "The call was refused before it reached the server"

        override fun equals(other: Any?): Boolean = other is Rejected && other.kind == kind

        override fun hashCode(): Int = kind.hashCode()

        override fun toString(): String = "Rejected(kind=$kind)"
    }

    /**
     * The TLS session could not be established, such as because the server presented a certificate that is not
     * trusted.
     *
     * @property diagnostic what the TLS layer reported, escaped, or `null` unless the diagnostics are on.
     * @since 1.0.0
     */
    public class Tls(public val diagnostic: String? = null) : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The TLS session with the server failed"

        override fun equals(other: Any?): Boolean = other is Tls && other.diagnostic == diagnostic

        override fun hashCode(): Int = diagnostic.hashCode()

        override fun toString(): String = "Tls"
    }

    /**
     * Kostgres refused to work with the server, the role or the request.
     *
     * @property reason why it refused.
     * @since 1.0.0
     */
    public class Unsupported(public val reason: UnsupportedReason) : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The server, the role or the request is not supported"

        override fun equals(other: Any?): Boolean = other is Unsupported && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Unsupported(reason=$reason)"
    }

    /**
     * A call could not join the transaction it ran inside.
     *
     * @property reason why it could not join.
     * @since 1.0.0
     */
    public class Incompatible(public val reason: IncompatibleReason) : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The call cannot join the transaction it runs inside"

        override fun equals(other: Any?): Boolean = other is Incompatible && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Incompatible(reason=$reason)"
    }

    /**
     * The options of a call were invalid; nothing reached the server.
     *
     * @property report every problem of the options, each under the path of its option.
     * @since 1.0.0
     */
    public class Invalid(public val report: ValidationReport) : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The options of the call are invalid"

        override fun equals(other: Any?): Boolean = other is Invalid && other.report.violations == report.violations

        override fun hashCode(): Int = report.violations.hashCode()

        override fun toString(): String = "Invalid(${report.errors.size} errors)"
    }

    /**
     * A read had to be served by a replica, and none was current enough.
     *
     * @since 1.0.0
     */
    public object NoReplica : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Transient

        override val message: String get() = "No replica can serve the read"

        override fun toString(): String = "NoReplica"
    }

    /**
     * Tenancy is on, and the caller has no tenant, so nothing was read or written.
     *
     * @since 1.0.0
     */
    public object NoTenant : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The caller has no tenant"

        override fun toString(): String = "NoTenant"
    }

    /**
     * A call of one tenant ran inside a transaction of another one.
     *
     * @since 1.0.0
     */
    public object ForeignTenant : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The transaction belongs to another tenant than the caller"

        override fun toString(): String = "ForeignTenant"
    }

    /**
     * The database was closed.
     *
     * @since 1.0.0
     */
    public object Closed : DatabaseFailure {
        override val classification: FailureClass get() = FailureClass.Permanent

        override val message: String get() = "The database was closed"

        override fun toString(): String = "Closed"
    }
}
