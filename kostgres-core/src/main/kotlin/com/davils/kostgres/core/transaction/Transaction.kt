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

package com.davils.kostgres.core.transaction

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.copy.CopyStatement
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import com.davils.kostgres.core.statement.Batch
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.Statement
import kotlinx.coroutines.flow.Flow
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import java.sql.Connection

/**
 * A transaction in progress, handed to the block of `transaction`, `read` and `committed`.
 *
 * Every call runs on the one connection of the transaction and returns an `Outcome`. The first failure fails the
 * whole transaction: the calls after it return that failure without reaching the server, and the transaction is
 * rolled back instead of committed, unless the failure happened inside a [savepoint]. A transaction is not meant to be
 * used by concurrent coroutines; calls of child coroutines run one after another.
 *
 * @since 1.0.0
 */
public interface Transaction {
    /**
     * Whether the transaction may only read.
     *
     * @since 1.0.0
     */
    public val isReadOnly: Boolean

    /**
     * The tenant the transaction runs for, or `null` without tenancy.
     *
     * @since 1.0.0
     */
    public val tenant: String?

    /**
     * The value of a successful call, or the end of the transaction: a failed call fails the whole transaction,
     * which is then rolled back and returns that failure. It lets a block read its results as values, such as
     * `val id = single(find) { row -> row["id", SqlType.Int8] }.bind()`.
     *
     * @param T the type of the result.
     * @return the value of the call.
     * @since 1.0.0
     */
    public fun <T> Outcome<T, DatabaseFailure>.bind(): T

    /**
     * Runs [statement] and counts the rows it changed.
     *
     * @param statement the statement.
     * @return the count of changed rows, zero for a statement that changes none.
     * @since 1.0.0
     */
    public suspend fun execute(statement: Statement): Outcome<Long, DatabaseFailure>

    /**
     * Runs [statement] and maps every row it returns with [row].
     *
     * A result of more rows than the most collected rows of `Limits` fails with `Unsupported`; read such a result
     * with [each] instead.
     *
     * @param T the type of the result.
     * @param statement the statement.
     * @param row maps the current row; it runs on the dispatcher of the database and must not suspend or keep the row.
     * @return the mapped rows.
     * @since 1.0.0
     */
    public suspend fun <T> query(statement: Statement, row: (Row) -> T): Outcome<List<T>, DatabaseFailure>

    /**
     * Runs [statement] and maps its first row with [row].
     *
     * @param T the type of the result.
     * @param statement the statement.
     * @param row maps the row.
     * @return the mapped row, or `null` if the statement returned none.
     * @since 1.0.0
     */
    public suspend fun <T : Any> single(statement: Statement, row: (Row) -> T): Outcome<T?, DatabaseFailure>

    /**
     * Sends every set of parameters of [batch] to the server together.
     *
     * @param batch the batch.
     * @return the count of changed rows of every set, in order.
     * @since 1.0.0
     */
    public suspend fun batch(batch: Batch): Outcome<List<Long>, DatabaseFailure>

    /**
     * Reads the result of [statement] through a cursor, [fetchSize] rows at a time, as a flow that emits every mapped
     * row, so a result of any size reads in constant memory. The flow is cold and belongs to this transaction: it
     * opens its cursor when it is collected, closes it when the collection ends, and must be collected inside the
     * block of the transaction.
     *
     * A failure of the database ends the collection and the transaction with that failure, as [bind] does. The
     * transaction stays retryable until the flow emits its first row; once a row left the flow, its consumer may have
     * acted on it, so the transaction is never tried again.
     *
     * @param T the type of a mapped row.
     * @param statement the statement.
     * @param fetchSize how many rows are fetched at once, from 1 to the largest fetch size of `Limits`, or `null` for
     *   the fetch size of the connection.
     * @param row maps the current row; it runs on the dispatcher of the database and must not keep the row.
     * @return the rows.
     * @throws IllegalArgumentException if [fetchSize] is outside its limits.
     * @since 1.0.0
     */
    public fun <T> rows(statement: Statement, fetchSize: Int? = null, row: (Row) -> T): Flow<T>

    /**
     * Copies the data of [source] into a table with `COPY ... FROM STDIN`.
     *
     * The source cannot be read twice, so a transaction that called [copyIn] is never tried again.
     *
     * @param statement the table, its columns and the format of the data.
     * @param source the data; it is read to its end and not closed.
     * @return the count of copied rows.
     * @since 1.0.0
     */
    public suspend fun copyIn(statement: CopyStatement, source: RawSource): Outcome<Long, DatabaseFailure>

    /**
     * Copies a table into [sink] with `COPY ... TO STDOUT`.
     *
     * The sink cannot be written twice, so a transaction that called [copyOut] is never tried again.
     *
     * @param statement the table, its columns and the format of the data.
     * @param sink receives the data; it is flushed and not closed.
     * @return the count of copied rows.
     * @since 1.0.0
     */
    public suspend fun copyOut(statement: CopyStatement, sink: RawSink): Outcome<Long, DatabaseFailure>

    /**
     * Runs [block] behind a savepoint: a failure inside it rolls back to the savepoint and fails only the savepoint,
     * while the transaction goes on, unless the failure ended the connection. Savepoints nest up to the largest
     * savepoint depth of `Limits`.
     *
     * @param T the type of the result.
     * @param block the work behind the savepoint.
     * @return the value of [block], or the failure inside it.
     * @since 1.0.0
     */
    public suspend fun <T> savepoint(block: suspend Transaction.() -> T): Outcome<T, DatabaseFailure>

    /**
     * Takes the advisory lock of [key] until the transaction ends, waiting for it at most the lock timeout of the
     * transaction.
     *
     * @param key the key.
     * @param mode whether the lock is exclusive or shared.
     * @return `Unit`, or a timeout of the kind `Lock` when another session held the lock too long.
     * @since 1.0.0
     */
    public suspend fun lock(key: LockKey, mode: LockMode = LockMode.Exclusive): Outcome<Unit, DatabaseFailure>

    /**
     * Takes the advisory lock of [key] until the transaction ends, if no other session holds it.
     *
     * @param key the key.
     * @param mode whether the lock is exclusive or shared.
     * @return whether the lock was taken.
     * @since 1.0.0
     */
    public suspend fun tryLock(key: LockKey, mode: LockMode = LockMode.Exclusive): Outcome<Boolean, DatabaseFailure>

    /**
     * Runs [block] with the JDBC connection of the transaction, for the modules of Kostgres that drive the
     * connection themselves. A `SQLException` thrown by [block] fails the transaction as a classified failure.
     * The connection refuses with an [IllegalStateException] to commit, roll back other than to a savepoint, close,
     * abort, unwrap or reconfigure itself, so the transaction stays in the hands of Kostgres.
     *
     * @param T the type of the result.
     * @param block the work on the connection; it runs on the dispatcher of the database.
     * @return the value of [block].
     * @throws IllegalStateException if [block] calls one of the refused methods of the connection.
     * @since 1.0.0
     */
    @DavilsInternal
    public suspend fun <T> connection(block: (Connection) -> T): Outcome<T, DatabaseFailure>

    /**
     * Marks the transaction as having consumed input that cannot be replayed, so it is never tried again.
     *
     * @since 1.0.0
     */
    @DavilsInternal
    public fun consumedInput()
}
