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

package com.davils.kostgres.kheck

import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.consume.Consumption
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.debug
import com.davils.kore.kheck.info
import com.davils.kore.kheck.log
import com.davils.kore.kheck.record.LogEventBuilder
import com.davils.kore.kheck.warn
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.FailureClass
import com.davils.kostgres.core.telemetry.DatabaseEvent
import kotlinx.coroutines.CoroutineScope

private const val DEFAULT_CONSUMER: String = "kostgres-kheck"
private const val POOL: String = "pool"
private const val NODE: String = "node"
private const val TRANSACTION: String = "transaction"
private const val LEADERSHIP: String = "leadership"
private const val DATABASE: String = "database"
private const val NODE_FIELD: String = "node"
private const val VERSION: String = "version"
private const val REASON: String = "reason"
private const val SQL_STATE: String = "sqlstate"
private const val CLASSIFICATION: String = "classification"
private const val REFUSED: String = "refused"
private const val ELECTION: String = "election"
private const val OPERATION: String = "operation"
private const val ELAPSED: String = "elapsed"
private const val CANCELLED: String = "cancelled"
private const val GAINED: String = "gained the leadership"
private const val LOST: String = "lost the leadership"
private const val TLS_ROTATED: String = "rotated the TLS material of the database"
private const val CLOSED: String = "closed the database"

/**
 * Writes the events of every database that publishes on this bus to [logger], from the moment of the call, through a
 * consumer of the topic `kostgres.database`.
 *
 * @receiver the bus the databases publish their events on, the one their telemetry names.
 * @param logger the logger, such as `logging.logger("kostgres")`; the events of pools, nodes, transactions and
 *   elections go to its children of those names.
 * @param owner the scope whose end detaches the consumer, or `null` to detach it only with the bus.
 * @param name the name of the consumer, unique on the topic.
 * @return the attached consumer, or why none was attached.
 * @since 1.0.0
 */
public fun EventBus.logDatabaseEvents(
    logger: Logger,
    owner: CoroutineScope? = null,
    name: String = DEFAULT_CONSUMER,
): Consumption {
    if (DatabaseEvent.TOPIC !in this) declare(DatabaseEvent.TOPIC)
    val topic = get(DatabaseEvent.TOPIC)
    return topic.consume(name = name, owner = owner) { handle { envelope -> logger.log(envelope.payload) } }
}

/**
 * Writes [event] to this logger as a structured record. A database that connected, was closed or rotated its
 * credentials or TLS logs at `Info`; a connection that was thrown away, a replica that stopped serving, a slow
 * transaction or credentials the server refused at `Warn`; a connection that could not be opened at `Debug`, or at
 * `Warn` when the server or the role was refused for good, since a pool retries and its health reports the rest.
 * Records carry names, kinds and SQLSTATE codes only, never a secret, a parameter or a server message.
 *
 * @receiver the logger.
 * @param event the event.
 * @since 1.0.0
 */
public fun Logger.log(event: DatabaseEvent) {
    when (event) {
        is DatabaseEvent.Connected -> connected(event)
        is DatabaseEvent.ConnectFailed -> connectFailed(event)
        is DatabaseEvent.ConnectionDiscarded -> discarded(event)
        is DatabaseEvent.CredentialsRotated -> rotated(event)
        is DatabaseEvent.ReplicaChanged -> replicaChanged(event)
        is DatabaseEvent.LeadershipChanged -> leadershipChanged(event)
        is DatabaseEvent.SlowTransaction -> slow(event)
        is DatabaseEvent.TlsRotated -> lifetime(database = event.database, message = TLS_ROTATED)
        is DatabaseEvent.Closed -> lifetime(database = event.database, message = CLOSED)
    }
}

private fun Logger.lifetime(database: String, message: String) {
    info {
        field(name = DATABASE, value = database)
        message
    }
}

private fun Logger.connected(event: DatabaseEvent.Connected) {
    info {
        field(name = DATABASE, value = event.database)
        field(name = NODE_FIELD, value = event.node)
        field(name = VERSION, value = event.serverVersion)
        "connected to the database"
    }
}

private fun Logger.connectFailed(event: DatabaseEvent.ConnectFailed) {
    if (event.failure.classification == FailureClass.Permanent) return refused(event)
    debug {
        field(name = DATABASE, value = event.database)
        field(name = NODE_FIELD, value = event.node)
        failed(event.failure)
        "could not connect to the database"
    }
}

private fun Logger.refused(event: DatabaseEvent.ConnectFailed) {
    warn {
        field(name = DATABASE, value = event.database)
        field(name = NODE_FIELD, value = event.node)
        failed(event.failure)
        "the database refused the connection for good"
    }
}

private fun Logger.discarded(event: DatabaseEvent.ConnectionDiscarded) {
    child(POOL).warn {
        field(name = DATABASE, value = event.database)
        field(name = NODE_FIELD, value = event.node)
        event.failure?.let { failure -> failed(failure) } ?: field(name = REASON, value = CANCELLED)
        "gave up a connection to the database"
    }
}

private fun Logger.rotated(event: DatabaseEvent.CredentialsRotated) {
    val level = LogLevel.Warn.takeIf { event.isRefused } ?: LogLevel.Info
    log(level) {
        field(name = DATABASE, value = event.database)
        field(name = REFUSED, value = event.isRefused)
        "rotated the credentials of the database"
    }
}

private fun Logger.replicaChanged(event: DatabaseEvent.ReplicaChanged) {
    val nodes = child(NODE)
    if (event.isServing) {
        return nodes.info {
            field(name = DATABASE, value = event.database)
            field(name = NODE_FIELD, value = event.node)
            "a replica serves reads"
        }
    }
    nodes.warn {
        field(name = DATABASE, value = event.database)
        field(name = NODE_FIELD, value = event.node)
        "a replica serves no reads any more"
    }
}

private fun Logger.leadershipChanged(event: DatabaseEvent.LeadershipChanged) {
    child(LEADERSHIP).info {
        field(name = DATABASE, value = event.database)
        field(name = ELECTION, value = event.election)
        GAINED.takeIf { event.isLeading } ?: LOST
    }
}

private fun Logger.slow(event: DatabaseEvent.SlowTransaction) {
    child(TRANSACTION).warn {
        field(name = DATABASE, value = event.database)
        field(name = OPERATION, value = event.operation)
        duration(ELAPSED, event.duration)
        "a transaction took longer than its threshold"
    }
}

private fun LogEventBuilder.failed(failure: DatabaseFailure) {
    field(name = REASON, value = failure::class.simpleName)
    field(name = CLASSIFICATION, value = failure.classification.name)
    if (failure is DatabaseFailure.Server) field(name = SQL_STATE, value = failure.state.value)
}
