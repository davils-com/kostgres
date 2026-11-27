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

package com.davils.kostgres.core.telemetry

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kostgres.core.failure.DatabaseFailure
import kotlin.time.Duration

private const val HASH_FACTOR: Int = 31

private const val NO_FAILURE: String = "none"

/**
 * What happened to a database, published on the bus of its telemetry under [TOPIC] while the topic has consumers.
 *
 * An event never carries a secret, a parameter value, a payload or the text of a server message beyond what its
 * failure keeps.
 *
 * @since 1.0.0
 */
public sealed interface DatabaseEvent : Event {
    /**
     * The name of the database.
     *
     * @since 1.0.0
     */
    public val database: String

    /**
     * A pool of the database opened a new connection and its handshake accepted the server and the role.
     *
     * @property database the name of the database.
     * @property node the node of the connection, `primary` or `replica-1` and so on.
     * @property serverVersion the version of PostgreSQL, such as `18.1`.
     * @since 1.0.0
     */
    public class Connected(
        override val database: String,
        public val node: String,
        public val serverVersion: String,
    ) : DatabaseEvent {
        override fun equals(other: Any?): Boolean = other is Connected &&
            other.database == database &&
            other.node == node &&
            other.serverVersion == serverVersion

        override fun hashCode(): Int = listOf(database, node, serverVersion).hashCode()

        override fun toString(): String = "Connected(database=$database, node=$node, serverVersion=$serverVersion)"
    }

    /**
     * A pool of the database could not open a connection, or its handshake refused the server or the role.
     *
     * @property database the name of the database.
     * @property node the node of the connection, `primary` or `replica-1` and so on.
     * @property failure why.
     * @since 1.0.0
     */
    public class ConnectFailed(
        override val database: String,
        public val node: String,
        public val failure: DatabaseFailure,
    ) : DatabaseEvent {
        override fun equals(other: Any?): Boolean =
            other is ConnectFailed && other.database == database && other.node == node && other.failure == failure

        override fun hashCode(): Int = listOf(database, node, failure).hashCode()

        override fun toString(): String = "ConnectFailed(database=$database, node=$node, failure=$failure)"
    }

    /**
     * A connection was thrown away instead of being returned to its pool, because its session could no longer be
     * trusted, such as after a cancellation or a broken connection.
     *
     * @property database the name of the database.
     * @property node the node of the connection, `primary` or `replica-1` and so on.
     * @property failure the failure that ended the session, or `null` when it was cancelled.
     * @since 1.0.0
     */
    public class ConnectionDiscarded(
        override val database: String,
        public val node: String,
        public val failure: DatabaseFailure?,
    ) : DatabaseEvent {
        override fun equals(other: Any?): Boolean = other is ConnectionDiscarded &&
            other.database == database &&
            other.node == node &&
            other.failure == failure

        override fun hashCode(): Int = listOf(database, node, failure).hashCode()

        override fun toString(): String =
            "ConnectionDiscarded(database=$database, node=$node, failure=${failure ?: NO_FAILURE})"
    }

    /**
     * The database fetched new credentials, and its pools replace the connections of the old ones.
     *
     * @property database the name of the database.
     * @property isRefused whether the server had refused the old credentials, rather than them running out.
     * @since 1.0.0
     */
    public class CredentialsRotated(override val database: String, public val isRefused: Boolean) : DatabaseEvent {
        override fun equals(other: Any?): Boolean =
            other is CredentialsRotated && other.database == database && other.isRefused == isRefused

        override fun hashCode(): Int = database.hashCode() * HASH_FACTOR + isRefused.hashCode()

        override fun toString(): String = "CredentialsRotated(database=$database, isRefused=$isRefused)"
    }

    /**
     * A replica started or stopped serving reads.
     *
     * @property database the name of the database.
     * @property node the replica, `replica-1` and so on.
     * @property isServing whether it serves reads now.
     * @since 1.0.0
     */
    public class ReplicaChanged(
        override val database: String,
        public val node: String,
        public val isServing: Boolean,
    ) : DatabaseEvent {
        override fun equals(other: Any?): Boolean = other is ReplicaChanged &&
            other.database == database &&
            other.node == node &&
            other.isServing == isServing

        override fun hashCode(): Int = listOf(database, node, isServing).hashCode()

        override fun toString(): String = "ReplicaChanged(database=$database, node=$node, isServing=$isServing)"
    }

    /**
     * A leader election of the database gained or lost the leadership.
     *
     * @property database the name of the database.
     * @property election the key of the election.
     * @property isLeading whether this process leads now.
     * @since 1.0.0
     */
    public class LeadershipChanged(
        override val database: String,
        public val election: String,
        public val isLeading: Boolean,
    ) : DatabaseEvent {
        override fun equals(other: Any?): Boolean = other is LeadershipChanged &&
            other.database == database &&
            other.election == election &&
            other.isLeading == isLeading

        override fun hashCode(): Int = listOf(database, election, isLeading).hashCode()

        override fun toString(): String =
            "LeadershipChanged(database=$database, election=$election, isLeading=$isLeading)"
    }

    /**
     * A transaction took longer than the slow threshold of the telemetry.
     *
     * @property database the name of the database.
     * @property operation the operation of the transaction, as its options name it.
     * @property duration how long it took.
     * @since 1.0.0
     */
    public class SlowTransaction(
        override val database: String,
        public val operation: String,
        public val duration: Duration,
    ) : DatabaseEvent {
        override fun equals(other: Any?): Boolean = other is SlowTransaction &&
            other.database == database &&
            other.operation == operation &&
            other.duration == duration

        override fun hashCode(): Int = listOf(database, operation, duration).hashCode()

        override fun toString(): String =
            "SlowTransaction(database=$database, operation=$operation, duration=$duration)"
    }

    /**
     * The identities or the trust anchors of the TLS context were rotated, and every pooled connection is replaced as
     * it is returned.
     *
     * @property database the name of the database.
     * @since 1.0.0
     */
    public class TlsRotated(override val database: String) : DatabaseEvent {
        override fun equals(other: Any?): Boolean = other is TlsRotated && other.database == database

        override fun hashCode(): Int = database.hashCode()

        override fun toString(): String = "TlsRotated(database=$database)"
    }

    /**
     * The database was closed.
     *
     * @property database the name of the database.
     * @since 1.0.0
     */
    public class Closed(override val database: String) : DatabaseEvent {
        override fun equals(other: Any?): Boolean = other is Closed && other.database == database

        override fun hashCode(): Int = database.hashCode()

        override fun toString(): String = "Closed(database=$database)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic every database publishes its events under, `kostgres.database`.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<DatabaseEvent> = TopicKey("kostgres.database")
    }
}
