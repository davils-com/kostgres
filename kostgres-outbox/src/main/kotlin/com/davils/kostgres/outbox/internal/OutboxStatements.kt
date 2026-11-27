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

package com.davils.kostgres.outbox.internal

import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.outbox.DeadLetter
import com.davils.kostgres.outbox.Delivery
import com.davils.kostgres.outbox.OutboxMessage
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class OutboxStatements(schema: Identifier) {
    private val messages = QualifiedName(schema, Identifier("outbox_message"))
    private val deadLetters = QualifiedName(schema, Identifier("outbox_dead_letter"))
    private val inbox = QualifiedName(schema, Identifier("inbox_message"))

    fun enqueue(message: OutboxMessage): Statement = statement(
        "insert into :messages (topic, key, payload) values (:topic, :key, :payload) returning id",
    ) {
        identifier(name = MESSAGES, value = messages)
        text(name = TOPIC, value = message.topic)
        text(name = KEY, value = message.key)
        bytes(name = PAYLOAD, value = message.payload)
    }

    fun claim(lease: Uuid, duration: Duration, limit: Int): Statement = statement(CLAIM) {
        identifier(name = MESSAGES, value = messages)
        uuid(name = LEASE, value = lease)
        double(name = "duration", value = duration.toDouble(DurationUnit.SECONDS))
        int(name = LIMIT, value = limit)
    }

    fun published(claimed: Claimed): Statement = statement("delete from :messages where id = :id and lease = :lease") {
        identifier(name = MESSAGES, value = messages)
        uuid(name = ID, value = claimed.delivery.id)
        uuid(name = LEASE, value = claimed.lease)
    }

    fun postponed(claimed: Claimed, pause: Duration): Statement = statement(POSTPONE) {
        identifier(name = MESSAGES, value = messages)
        uuid(name = ID, value = claimed.delivery.id)
        uuid(name = LEASE, value = claimed.lease)
        double(name = "pause", value = pause.toDouble(DurationUnit.SECONDS))
    }

    fun buried(claimed: Claimed, error: String): Statement = statement(BURY) {
        identifier(name = MESSAGES, value = messages)
        identifier(name = DEAD, value = deadLetters)
        uuid(name = ID, value = claimed.delivery.id)
        uuid(name = LEASE, value = claimed.lease)
        text(name = "error", value = error.take(MAX_ERROR_LENGTH))
    }

    fun deadLetters(limit: Int): Statement = statement(
        "select id, topic, key, payload, attempts, created_at, failed_at, error from :dead " +
            "order by failed_at, id limit :limit",
    ) {
        identifier(name = DEAD, value = deadLetters)
        int(name = LIMIT, value = limit)
    }

    fun requeued(id: Uuid): Statement = statement(REQUEUE) {
        identifier(name = MESSAGES, value = messages)
        identifier(name = DEAD, value = deadLetters)
        uuid(name = ID, value = id)
    }

    fun processed(consumer: String, id: Uuid): Statement = statement(
        "insert into :inbox (consumer, id) values (:consumer, :id) on conflict do nothing",
    ) {
        identifier(name = INBOX, value = inbox)
        text(name = CONSUMER, value = consumer)
        uuid(name = ID, value = id)
    }

    fun pruned(consumer: String, before: Instant): Statement = statement(
        "delete from :inbox where consumer = :consumer and processed_at < :before",
    ) {
        identifier(name = INBOX, value = inbox)
        text(name = CONSUMER, value = consumer)
        instant(name = "before", value = before)
    }

    companion object {
        private const val MESSAGES: String = "messages"
        private const val DEAD: String = "dead"
        private const val INBOX: String = "inbox"
        private const val LEASE: String = "lease"
        private const val ID: String = "id"
        private const val CONSUMER: String = "consumer"
        private const val LIMIT: String = "limit"
        private const val TOPIC: String = "topic"
        private const val KEY: String = "key"
        private const val PAYLOAD: String = "payload"
        private const val ATTEMPTS: String = "attempts"
        private const val CREATED_AT: String = "created_at"

        private const val CLAIM: String =
            "with candidate as ( " +
                "select due.position from :messages due " +
                "where due.available_at <= now() " +
                "and (due.lease_until is null or due.lease_until < now()) " +
                "and not exists ( " +
                "select 1 from :messages earlier " +
                "where earlier.topic = due.topic and earlier.key = due.key " +
                "and earlier.position < due.position " +
                ") " +
                "order by due.position " +
                "limit :limit " +
                "for update skip locked " +
                ") " +
                "update :messages claimed " +
                "set lease = :lease, " +
                "lease_until = now() + make_interval(secs => :duration), " +
                "attempts = claimed.attempts + 1 " +
                "from candidate " +
                "where claimed.position = candidate.position " +
                "returning claimed.position, claimed.id, claimed.topic, claimed.key, claimed.payload, " +
                "claimed.attempts, claimed.created_at"

        private const val POSTPONE: String =
            "update :messages " +
                "set available_at = now() + make_interval(secs => :pause), lease = null, lease_until = null " +
                "where id = :id and lease = :lease"

        private const val BURY: String =
            "with moved as ( " +
                "delete from :messages where id = :id and lease = :lease " +
                "returning id, topic, key, payload, created_at, attempts " +
                ") " +
                "insert into :dead (id, topic, key, payload, created_at, attempts, error) " +
                "select id, topic, key, payload, created_at, attempts, :error from moved"

        private const val REQUEUE: String =
            "with moved as ( " +
                "delete from :dead where id = :id returning id, topic, key, payload, created_at " +
                ") " +
                "insert into :messages (id, topic, key, payload, created_at) " +
                "select id, topic, key, payload, created_at from moved"

        fun claimedOf(row: Row, lease: Uuid): Claimed {
            val message = OutboxMessage(
                topic = row[TOPIC, SqlType.Text],
                key = row[KEY, SqlType.Text],
                payload = row[PAYLOAD, SqlType.Bytea],
            )
            val delivery = Delivery(
                id = row[ID, SqlType.Uuid],
                message = message,
                attempt = row[ATTEMPTS, SqlType.Int4],
                createdAt = row[CREATED_AT, SqlType.Timestamptz],
            )
            return Claimed(position = row["position", SqlType.Int8], lease = lease, delivery = delivery)
        }

        fun deadLetterOf(row: Row): DeadLetter {
            val message = OutboxMessage(
                topic = row[TOPIC, SqlType.Text],
                key = row[KEY, SqlType.Text],
                payload = row[PAYLOAD, SqlType.Bytea],
            )
            return DeadLetter(
                id = row[ID, SqlType.Uuid],
                message = message,
                attempts = row[ATTEMPTS, SqlType.Int4],
                createdAt = row[CREATED_AT, SqlType.Timestamptz],
                failedAt = row["failed_at", SqlType.Timestamptz],
                error = row["error", SqlType.Text],
            )
        }
    }
}
