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

package com.davils.kostgres.exposed

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.core.transaction.TransactionOptionsBuilder
import com.davils.kostgres.exposed.internal.ExposedBridge
import com.davils.kostgres.exposed.internal.RowStream
import kotlinx.coroutines.flow.Flow
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction

/**
 * Runs the DSL of Exposed inside the transactions of a [Database], built by [exposed].
 *
 * Kostgres keeps the transaction: it opens, commits and rolls it back, retries it and classifies its failures, while
 * Exposed only writes and runs statements on its connection. Exposed can neither commit, roll back nor close that
 * connection, and its own retries are off. Its statements therefore mix freely with those of Kostgres, such as a
 * message of the outbox, in one transaction.
 *
 * A failure of the database inside a block of Exposed ends the block and the transaction with that failure,
 * classified as any other. Exposed logs no statement text, since no logger is set.
 *
 * @property configuration the description of how Exposed runs.
 * @since 1.0.0
 */
public class ExposedDatabase internal constructor(
    private val database: Database,
    public val configuration: ExposedConfiguration,
) : AutoCloseable {
    private val bridge = ExposedBridge(configuration)

    /**
     * Runs [block] in a transaction of the database that may write, as [Database.transaction] does.
     *
     * @param T the type of the result.
     * @param options tunes the transaction.
     * @param block the work, on the transaction of Exposed; it runs on the dispatcher of the database.
     * @return the value of [block], or why the transaction failed.
     * @throws Throwable whatever [block] throws other than a failure of the database, after the rollback.
     * @since 1.0.0
     */
    public suspend fun <T> transaction(
        options: TransactionOptionsBuilder.() -> Unit = {},
        block: JdbcTransaction.() -> T,
    ): Outcome<T, DatabaseFailure> = database.transaction(options) { run(this, block).bind() }

    /**
     * Runs [block] in a transaction of the database that only reads, as [Database.read] does.
     *
     * @param T the type of the result.
     * @param options tunes the transaction.
     * @param block the work, on the transaction of Exposed.
     * @return the value of [block], or why the transaction failed.
     * @throws Throwable whatever [block] throws other than a failure of the database, after the rollback.
     * @since 1.0.0
     */
    public suspend fun <T> read(
        options: TransactionOptionsBuilder.() -> Unit = {},
        block: JdbcTransaction.() -> T,
    ): Outcome<T, DatabaseFailure> = database.read(options) { run(this, block).bind() }

    /**
     * Runs [block] inside [transaction], a transaction of Kostgres that is already open, so the statements of
     * Exposed and those of Kostgres commit or roll back together.
     *
     * @param T the type of the result.
     * @param transaction the open transaction.
     * @param block the work, on the transaction of Exposed.
     * @return the value of [block], or the failure of the database it ran into.
     * @since 1.0.0
     */
    public suspend fun <T> run(transaction: Transaction, block: JdbcTransaction.() -> T): Outcome<T, DatabaseFailure> =
        transaction.connection { connection -> bridge.run(connection, block) }

    /**
     * Streams the rows of [rows] to [collect] in a transaction that only reads, fetching them from the server in
     * batches of the fetch size while [collect] takes them. The transaction is not retried, since [collect] may
     * already have seen rows; it ends once [collect] returns, so [collect] must not keep the flow.
     *
     * @param R the type of a row.
     * @param T the type of the result.
     * @param options tunes the transaction.
     * @param rows the query, on the transaction of Exposed, such as `Table.selectAll().map { ... }.asSequence()`.
     * @param collect what is done with the rows.
     * @return the value of [collect], or why the transaction failed.
     * @throws Throwable whatever [rows] or [collect] throw other than a failure of the database.
     * @since 1.0.0
     */
    public suspend fun <R, T> stream(
        options: TransactionOptionsBuilder.() -> Unit = {},
        rows: JdbcTransaction.() -> Sequence<R>,
        collect: suspend (Flow<R>) -> T,
    ): Outcome<T, DatabaseFailure> = database.read(options = streamed(options)) {
        val stream = RowStream<R>(configuration.streamBuffer)
        val drained = stream.drained(
            produce = { run(this) { stream.feed(rows()) } },
            collect = collect,
        )
        drained.bind()
    }

    /**
     * Releases what Exposed keeps of this database. The database itself stays open.
     *
     * @since 1.0.0
     */
    override fun close() {
        bridge.close()
    }

    override fun toString(): String = "ExposedDatabase(${database.configuration.name})"

    private companion object {
        private fun streamed(options: TransactionOptionsBuilder.() -> Unit): TransactionOptionsBuilder.() -> Unit = {
            options()
            isRetried = false
        }
    }
}
