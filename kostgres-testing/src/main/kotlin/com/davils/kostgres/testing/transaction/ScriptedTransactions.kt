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

package com.davils.kostgres.testing.transaction

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Transactions
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.core.transaction.TransactionOptionsBuilder
import com.davils.kostgres.testing.transaction.internal.Aborted
import com.davils.kostgres.testing.transaction.internal.Script
import com.davils.kostgres.testing.transaction.internal.ScriptedTransaction
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Transactions without a server, for the unit tests of code that takes [Transactions], such as a repository. Every
 * statement answers as the script says and every transaction is recorded with what it ran and how it ended.
 *
 * A transaction behaves as one of Kostgres does where a test can tell: a failure bound with `bind()` ends the block
 * and rolls the transaction back, a statement that fails marks the transaction as failed so it rolls back unless a
 * savepoint around the statement caught the failure, and a block that throws rolls back and the exception passes
 * on. The options of a transaction are not applied, transactions are never retried and never join each other, and
 * `connection` is refused, so code that drives the connection itself needs a real database.
 *
 * @param script describes what the statements answer.
 * @since 1.0.0
 */
public class ScriptedTransactions(script: ScriptBuilder.() -> Unit = {}) : Transactions {
    private val scripted = scriptOf(script)
    private val recorded: MutableList<RecordedTransaction> = CopyOnWriteArrayList()

    /**
     * The transactions that ended, in the order they ended.
     *
     * @since 1.0.0
     */
    public val history: List<RecordedTransaction> get() = recorded.toList()

    /**
     * The statements of every transaction that ended, in order.
     *
     * @since 1.0.0
     */
    public val statements: List<RecordedStatement>
        get() {
            val ended = recorded.toList()
            return ended.flatMap { transaction -> transaction.statements }
        }

    override suspend fun <T> transaction(
        options: TransactionOptionsBuilder.() -> Unit,
        block: suspend Transaction.() -> T,
    ): Outcome<T, DatabaseFailure> = ran(isReadOnly = false, block = block)

    override suspend fun <T> read(
        options: TransactionOptionsBuilder.() -> Unit,
        block: suspend Transaction.() -> T,
    ): Outcome<T, DatabaseFailure> = ran(isReadOnly = true, block = block)

    override fun toString(): String = "ScriptedTransactions(${recorded.size} transactions)"

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> ran(isReadOnly: Boolean, block: suspend Transaction.() -> T): Outcome<T, DatabaseFailure> {
        val transaction = ScriptedTransaction(script = scripted, isReadOnly = isReadOnly)
        val outcome = try {
            Outcome.Success(transaction.block())
        } catch (aborted: Aborted) {
            if (aborted.owner !== transaction) rolledBack(transaction, aborted)
            Outcome.Failure(aborted.failure)
        } catch (thrown: Throwable) {
            rolledBack(transaction, thrown)
        }
        return settled(transaction, outcome)
    }

    private fun rolledBack(transaction: ScriptedTransaction, thrown: Throwable): Nothing {
        ended(transaction, TransactionEnd.RolledBack)
        throw thrown
    }

    private fun <T> settled(
        transaction: ScriptedTransaction,
        outcome: Outcome<T, DatabaseFailure>,
    ): Outcome<T, DatabaseFailure> {
        val failure = when (outcome) {
            is Outcome.Failure -> outcome.failure
            is Outcome.Success -> transaction.failure ?: scripted.commitFailure()
        }
        ended(transaction, TransactionEnd.Committed.takeIf { failure == null } ?: TransactionEnd.RolledBack)
        return failure?.let { failed -> Outcome.Failure(failed) } ?: outcome
    }

    private fun ended(transaction: ScriptedTransaction, end: TransactionEnd) {
        recorded += RecordedTransaction(
            isReadOnly = transaction.isReadOnly,
            end = end,
            statements = transaction.statements.toList(),
            copies = transaction.copies.toList(),
            locks = transaction.locks.toList(),
        )
    }

    private companion object {
        private fun scriptOf(script: ScriptBuilder.() -> Unit): Script {
            val builder = ScriptBuilder()
            builder.script()
            return builder.build()
        }
    }
}
