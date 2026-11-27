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

package com.davils.kostgres.notification

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.coroutines.CoroutineScope

private const val MAX_PAYLOAD_BYTES: Int = 7_999

/**
 * Builds a notifier of this database whose listener runs in [scope].
 *
 * @receiver the database.
 * @param scope the scope the listener runs in; ending it ends the listener.
 * @param configure describes the notifier.
 * @return the notifier.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
 * @since 1.0.0
 */
public fun Database.notifier(scope: CoroutineScope, configure: NotifierBuilder.() -> Unit = {}): Notifier {
    val builder = NotifierBuilder()
    builder.configure()
    return Notifier(database = this, scope = scope, configuration = builder.build())
}

/**
 * Sends [payload] to the listeners of [channel] with `pg_notify`, as part of this transaction: the notification goes
 * out only when the transaction commits. Channel and payload travel as bound parameters.
 *
 * @receiver the transaction.
 * @param channel the channel.
 * @param payload the payload, fewer than 8000 bytes in UTF-8; empty by default.
 * @return nothing; `Unsupported` with [UnsupportedReason.PayloadTooLarge] for a payload that is too large.
 * @since 1.0.0
 */
public suspend fun Transaction.notify(channel: Identifier, payload: String = ""): Outcome<Unit, DatabaseFailure> {
    val size = payload.encodeToByteArray().size
    if (size > MAX_PAYLOAD_BYTES) return Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.PayloadTooLarge))
    val sent = statement("select pg_notify(:channel, :payload)") {
        text(name = "channel", value = channel.value)
        text(name = "payload", value = payload)
    }
    return execute(sent).map { }
}
