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

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.core.transaction.TransactionOptionsBuilder

/**
 * Runs work in transactions. A repository takes this interface, so a test or a mock mode can hand it a database
 * without a server, such as the passthrough of `kostgres-testing`.
 *
 * A call inside the block of another call of the same database joins its transaction instead of opening a second
 * one: it runs on the same connection, keeps its isolation, can only tighten its timeouts, and fails with
 * `Incompatible` when it writes inside a transaction that only reads or asks for a stricter isolation.
 *
 * @since 1.0.0
 */
public interface Transactions {
    /**
     * Runs [block] in a transaction that may write and commits it, or rolls it back when [block] or a call inside it
     * failed. A failure the server rolled back before the commit, such as a serialization failure, a deadlock or a
     * lost connection, runs [block] again as the resilience of the database allows; [block] must therefore have no
     * effects outside the database, or the options must switch retrying off.
     *
     * @param T the type of the result.
     * @param options tunes the transaction.
     * @param block the work.
     * @return the value of [block], or why the transaction failed.
     * @throws Throwable whatever [block] throws other than a failure of the database, after the rollback.
     * @since 1.0.0
     */
    public suspend fun <T> transaction(
        options: TransactionOptionsBuilder.() -> Unit = {},
        block: suspend Transaction.() -> T,
    ): Outcome<T, DatabaseFailure>

    /**
     * Runs [block] in a transaction that only reads, on the primary or on a replica as its read preference decides,
     * and ends it. It is tried again like [transaction].
     *
     * @param T the type of the result.
     * @param options tunes the transaction.
     * @param block the work.
     * @return the value of [block], or why the transaction failed.
     * @throws Throwable whatever [block] throws other than a failure of the database.
     * @since 1.0.0
     */
    public suspend fun <T> read(
        options: TransactionOptionsBuilder.() -> Unit = {},
        block: suspend Transaction.() -> T,
    ): Outcome<T, DatabaseFailure>
}
