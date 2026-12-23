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

package com.davils.kostgres.testing.transaction.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.copy.CopyStatement
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import com.davils.kostgres.core.statement.Batch
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.testing.transaction.RecordedCopy
import com.davils.kostgres.testing.transaction.RecordedStatement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import java.sql.Connection
import java.util.concurrent.CopyOnWriteArrayList

internal class ScriptedTransaction(private val script: Script, override val isReadOnly: Boolean) : Transaction {
    val statements: MutableList<RecordedStatement> = CopyOnWriteArrayList()
    val copies: MutableList<RecordedCopy> = CopyOnWriteArrayList()
    val locks: MutableList<LockKey> = CopyOnWriteArrayList()

    @Volatile
    var failure: DatabaseFailure? = null

    override val tenant: String? get() = null

    override fun <T> Outcome<T, DatabaseFailure>.bind(): T = when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> throw Aborted(owner = this@ScriptedTransaction, failure = failure)
    }

    override suspend fun execute(statement: Statement): Outcome<Long, DatabaseFailure> =
        answered(statement).map { answer -> answer.affected }

    override suspend fun <T> query(statement: Statement, row: (Row) -> T): Outcome<List<T>, DatabaseFailure> =
        answered(statement).map { answer -> answer.rows.map { values -> row(MapRow(values)) } }

    override suspend fun <T : Any> single(statement: Statement, row: (Row) -> T): Outcome<T?, DatabaseFailure> =
        answered(statement).map { answer -> answer.rows.firstOrNull()?.let { values -> row(MapRow(values)) } }

    override suspend fun batch(batch: Batch): Outcome<List<Long>, DatabaseFailure> {
        batch.values.forEach { values -> statements += RecordedStatement(sql = batch.sql, values = values) }
        val answer = script.answerOf(batch.sql)
        return settled(answer).map { scripted -> List(batch.size) { scripted.affected } }
    }

    override fun <T> rows(statement: Statement, fetchSize: Int?, row: (Row) -> T): Flow<T> = flow {
        val rows = when (val answer = answered(statement)) {
            is Outcome.Success -> answer.value.rows
            is Outcome.Failure -> throw Aborted(owner = this@ScriptedTransaction, failure = answer.failure)
        }
        rows.forEach { values -> emit(row(MapRow(values))) }
    }

    @Suppress("MissingUseCall")
    override suspend fun copyIn(statement: CopyStatement, source: RawSource): Outcome<Long, DatabaseFailure> {
        val input = source.buffered()
        copies += RecordedCopy(statement = statement, isIn = true, data = input.readByteArray())
        return settled(script.copyOf(statement.table.quoted)).map { answer -> answer.affected }
    }

    override suspend fun copyOut(statement: CopyStatement, sink: RawSink): Outcome<Long, DatabaseFailure> {
        val answer = script.copyOf(statement.table.quoted)
        copies += RecordedCopy(statement = statement, isIn = false, data = answer.data.toByteArray())
        val settled = settled(answer)
        if (settled is Outcome.Success) written(sink, answer.data.toByteArray())
        return settled.map { scripted -> scripted.affected }
    }

    override suspend fun <T> savepoint(block: suspend Transaction.() -> T): Outcome<T, DatabaseFailure> {
        val before = failure
        val outcome = try {
            Outcome.Success(block())
        } catch (aborted: Aborted) {
            if (aborted.owner !== this) throw aborted
            Outcome.Failure(aborted.failure)
        }
        val inside = failure.takeIf { current -> current !== before }
        failure = before
        return inside?.let { failed -> Outcome.Failure(failed) } ?: outcome
    }

    override suspend fun lock(key: LockKey, mode: LockMode): Outcome<Unit, DatabaseFailure> {
        locks += key
        if (key !in script.held) return Outcome.Success(Unit)
        val timeout = DatabaseFailure.Timeout(kind = TimeoutKind.Lock, phase = Phase.Execute)
        failure = failure ?: timeout
        return Outcome.Failure(timeout)
    }

    override suspend fun tryLock(key: LockKey, mode: LockMode): Outcome<Boolean, DatabaseFailure> {
        locks += key
        return Outcome.Success(key !in script.held)
    }

    @DavilsInternal
    override suspend fun <T> connection(block: (Connection) -> T): Outcome<T, DatabaseFailure> =
        Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.NoConnection))

    @DavilsInternal
    override fun consumedInput(): Unit = Unit

    private fun answered(statement: Statement): Outcome<Answer, DatabaseFailure> {
        statements += RecordedStatement(sql = statement.sql, values = statement.values)
        return settled(script.answerOf(statement.sql))
    }

    private fun settled(answer: Answer): Outcome<Answer, DatabaseFailure> {
        val refusal = answer.failure ?: return Outcome.Success(answer)
        failure = failure ?: refusal
        return Outcome.Failure(refusal)
    }

    private fun <T, R> Outcome<T, DatabaseFailure>.map(transform: (T) -> R): Outcome<R, DatabaseFailure> = when (this) {
        is Outcome.Success -> Outcome.Success(transform(value))
        is Outcome.Failure -> this
    }

    private companion object {
        @Suppress("MissingUseCall")
        private fun written(sink: RawSink, data: ByteArray) {
            val output = sink.buffered()
            output.write(data)
            output.flush()
        }
    }
}
