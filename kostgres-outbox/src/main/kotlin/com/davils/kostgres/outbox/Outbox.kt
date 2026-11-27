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

package com.davils.kostgres.outbox

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.map
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.migration.MigrationSource
import com.davils.kostgres.migration.Migrator
import com.davils.kostgres.migration.MigratorBuilder
import com.davils.kostgres.migration.inMemory
import com.davils.kostgres.migration.migrator
import com.davils.kostgres.outbox.internal.MAX_TEXT_LENGTH
import com.davils.kostgres.outbox.internal.OutboxMeters
import com.davils.kostgres.outbox.internal.OutboxStatements
import com.davils.kostgres.outbox.internal.isText
import com.davils.kostgres.outbox.internal.schemaOf
import kotlinx.coroutines.CoroutineScope
import kotlin.uuid.Uuid

/**
 * A transactional outbox, built by [outbox]: messages are written in the transaction of the caller, so they exist
 * exactly when the work they announce committed, and a [Relay] publishes them at least once.
 *
 * The messages of one topic and key are published in the order their transactions committed: [enqueue] takes a
 * lock of the transaction for the topic and key, so two writers of the same key follow each other, and a relay only
 * claims the oldest message of a key. A message the relay gave up on becomes a [DeadLetter] and no longer holds back
 * the later messages of its key.
 *
 * The tables live in the schema of the configuration and come from [migrations], best applied through [migrator].
 *
 * @property configuration the description of the outbox.
 * @since 1.0.0
 */
public class Outbox internal constructor(
    private val database: Database,
    public val configuration: OutboxConfiguration,
) {
    private val statements = OutboxStatements(configuration.schema)
    private val meters: OutboxMeters? = metersOf(database)

    /**
     * The migrations that create the tables of the outbox and the inbox in the schema of the configuration.
     *
     * @param grantee the role the application connects as, when another role owns the schema: it is granted the use
     *   of the schema and reading and writing the tables, nothing more. The grantee is part of the migration, so it
     *   stays the same once applied.
     * @return the migrations.
     * @since 1.0.0
     */
    public fun migrations(grantee: Identifier? = null): MigrationSource = inMemory {
        sql(version = "1", description = "create the outbox and the inbox") { schemaOf(configuration.schema, grantee) }
    }

    /**
     * A migrator of [migrations] that keeps its history in the table `outbox_history` of the schema of the outbox and
     * creates that schema, as [configure] may change.
     *
     * @param grantee the role the application connects as, as [migrations] takes it.
     * @param configure tunes the migrator, such as the owner of the schema.
     * @return the migrator.
     * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
     * @since 1.0.0
     */
    public fun migrator(grantee: Identifier? = null, configure: MigratorBuilder.() -> Unit = {}): Migrator =
        database.migrator(migrations(grantee)) {
            table = HISTORY
            schema = configuration.schema
            isSchemaCreated = true
            configure()
        }

    /**
     * Writes [message] in [transaction], so it is published only if the transaction commits.
     *
     * @param transaction the transaction of the caller, one that may write.
     * @param message the message.
     * @return the identity of the message, which every [Delivery] of it carries; or why writing it failed, such as
     *   a timeout of the kind `Lock` while another transaction held the same topic and key too long.
     * @since 1.0.0
     */
    public suspend fun enqueue(transaction: Transaction, message: OutboxMessage): Outcome<Uuid, DatabaseFailure> {
        val written = transaction.lock(lockOf(message)).flatMap {
            transaction.single(statements.enqueue(message)) { row -> row["id", SqlType.Uuid] }
        }
        return written.map { id -> requireNotNull(id) }
    }

    /**
     * Starts a relay in [scope] that publishes the messages of this outbox through [publisher]. Several relays, in
     * one process or many, share the work without publishing a message twice while its lease lasts.
     *
     * @param scope the scope the relay runs in; ending it ends the relay.
     * @param publisher where the messages go.
     * @return the running relay.
     * @since 1.0.0
     */
    public fun relay(scope: CoroutineScope, publisher: Publisher): Relay = Relay(
        database = database,
        statements = statements,
        configuration = configuration,
        publisher = publisher,
        scope = scope,
        meters = meters,
    )

    /**
     * The messages the relays gave up on, the oldest failure first.
     *
     * @param limit how many to read, from 1 to 100; 20 by default, since each holds its payload of up to 1 MiB.
     * @return the dead letters, or why reading them failed.
     * @throws IllegalArgumentException if [limit] is out of range.
     * @since 1.0.0
     */
    public suspend fun deadLetters(limit: Int = DEFAULT_LIMIT): Outcome<List<DeadLetter>, DatabaseFailure> {
        require(limit in 1..MAX_LIMIT) { "A limit is between 1 and $MAX_LIMIT" }
        return database.read { query(statements.deadLetters(limit), OutboxStatements::deadLetterOf).bind() }
    }

    /**
     * Moves the dead letter [id] back into the outbox, behind the messages already waiting, with its attempts reset.
     *
     * @param id the identity of the message.
     * @return whether a dead letter of [id] existed, or why moving it failed.
     * @since 1.0.0
     */
    public suspend fun requeue(id: Uuid): Outcome<Boolean, DatabaseFailure> =
        database.transaction { execute(statements.requeued(id)).bind() == 1L }

    /**
     * The inbox of [consumer], which records the messages it processed so it processes each once.
     *
     * @param consumer the name of the consumer, 1 to 200 characters without control characters.
     * @return the inbox.
     * @throws IllegalArgumentException if [consumer] breaks its rule.
     * @since 1.0.0
     */
    public fun inbox(consumer: String): Inbox {
        require(isText(consumer, MAX_TEXT_LENGTH)) { "A consumer is 1 to $MAX_TEXT_LENGTH characters without controls" }
        return Inbox(database = database, statements = statements, consumer = consumer)
    }

    override fun toString(): String = "Outbox(schema=${configuration.schema})"

    private fun lockOf(message: OutboxMessage): LockKey {
        val topic = message.topic
        return LockKey.of("$LOCK_PREFIX${configuration.schema}/${topic.length}/$topic/${message.key}")
    }

    private companion object {
        private const val LOCK_PREFIX: String = "kostgres.outbox/"
        private const val DEFAULT_LIMIT: Int = 20
        private const val MAX_LIMIT: Int = 100
        private val HISTORY: Identifier = Identifier("outbox_history")

        private fun metersOf(database: Database): OutboxMeters? {
            val registry = database.configuration.telemetry.meters ?: return null
            return OutboxMeters(registry)
        }
    }
}
