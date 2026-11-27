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
import com.davils.kore.core.outcome.map
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.outbox.internal.OutboxStatements
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The inbox of one consumer, built by [Outbox.inbox]: it records the messages the consumer processed, in the
 * transaction that processed them, so a message delivered twice changes the database once.
 *
 * @property consumer the name of the consumer.
 * @since 1.0.0
 */
public class Inbox internal constructor(
    private val database: Database,
    private val statements: OutboxStatements,
    public val consumer: String,
) {
    /**
     * Records [id] in [transaction] and tells whether this is the first time. Processing the message in the same
     * transaction only when this returns `true` processes it once: a second delivery waits for the first transaction
     * and finds the record once it committed.
     *
     * @param transaction the transaction that processes the message.
     * @param id the identity of the message, [Delivery.id].
     * @return whether the message is new to this consumer, or why recording it failed.
     * @since 1.0.0
     */
    public suspend fun once(transaction: Transaction, id: Uuid): Outcome<Boolean, DatabaseFailure> =
        transaction.execute(statements.processed(consumer, id)).map { rows -> rows == 1L }

    /**
     * Forgets the messages this consumer processed before [before], in a transaction of its own. A message
     * delivered again after it was forgotten counts as new.
     *
     * @param before the instant before which records go.
     * @return how many records went, or why pruning failed.
     * @since 1.0.0
     */
    public suspend fun prune(before: Instant): Outcome<Long, DatabaseFailure> =
        database.transaction { execute(statements.pruned(consumer, before)).bind() }

    override fun toString(): String = "Inbox(consumer=$consumer)"
}
