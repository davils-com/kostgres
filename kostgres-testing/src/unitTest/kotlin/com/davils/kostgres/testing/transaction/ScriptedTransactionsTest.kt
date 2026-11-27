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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.copy.CopyStatement
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.batch
import com.davils.kostgres.core.statement.statement
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.toList
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

private const val FIND: String = "select id, email from users where email = :email"
private const val INSERT: String = "insert into users (email) values (:email)"
private const val ADA: String = "ada@example.org"
private const val EMAIL: String = "email"
private const val STATEMENTS: Int = 3
private const val FIRST: Int = 1
private const val SECOND: Int = 2
private const val THIRD: Int = 3
private val USERS: QualifiedName = QualifiedName(schema = null, name = Identifier("users"))
private val KEY: LockKey = LockKey.of("jobs")
private val CONFLICT: DatabaseFailure = DatabaseFailure.Rejected(RejectionKind.Saturated)

private fun found(email: String) = statement(FIND) { text(name = EMAIL, value = email) }

private fun inserted(email: String) = statement(INSERT) { text(name = EMAIL, value = email) }

class ScriptedTransactionsTest : FunSpec({
    context("a scripted statement") {
        test("answers with its rows and records what it sent") {
            val transactions = ScriptedTransactions {
                on("select id,  email\n from users where email = :email") { rows(mapOf("id" to 1L, EMAIL to ADA)) }
                on(Regex("^insert into users")) { affected(1) }
            }
            val found = transactions.read {
                val user = single(found(ADA)) { row -> row["id", SqlType.Int8] }.bind()
                val all = query(found(ADA)) { row -> row[EMAIL, SqlType.Text] }.bind()
                user to all
            }
            found shouldBe Outcome.Success(1L to listOf(ADA))
            transactions.transaction { execute(inserted(ADA)).bind() } shouldBe Outcome.Success(1L)

            val history = transactions.history
            history shouldHaveSize 2
            history[0].isReadOnly shouldBe true
            history[0].end shouldBe TransactionEnd.Committed
            history[1].isReadOnly shouldBe false
            transactions.statements.map { recorded -> recorded.values } shouldBe List(STATEMENTS) { listOf(ADA) }
            transactions.statements.last().sql shouldBe INSERT
            transactions.statements.last().toString() shouldBe "RecordedStatement(sql=$INSERT, parameters=1)"
            history[0].toString() shouldBe "RecordedTransaction(isReadOnly=true, end=Committed, statements=2)"
            transactions.toString() shouldBe "ScriptedTransactions(2 transactions)"
        }

        test("gives each answer as often as it may and then the next") {
            val transactions = ScriptedTransactions {
                on(INSERT) {
                    affected(1)
                    times = 1
                }
                on(INSERT) { affected(0) }
            }
            val counts = transactions.transaction {
                listOf(execute(inserted(ADA)).bind(), execute(inserted(ADA)).bind(), execute(inserted(ADA)).bind())
            }
            counts shouldBe Outcome.Success(listOf(1L, 0L, 0L))
            shouldThrow<IllegalArgumentException> { AnswerBuilder().times = 0 }
        }

        test("fails a statement no rule matches, unless the script is lenient") {
            val strict = ScriptedTransactions()
            val refused = shouldThrow<IllegalStateException> { strict.transaction { execute(inserted(ADA)) } }
            refused.message shouldContain INSERT
            strict.history.single().end shouldBe TransactionEnd.RolledBack

            val lenient = ScriptedTransactions { isStrict = false }
            lenient.read { query(found(ADA)) { row -> row }.bind() } shouldBe Outcome.Success(emptyList())
            lenient.read { single(found(ADA)) { row -> row }.bind() } shouldBe Outcome.Success(null)
        }

        test("reads a scripted row strictly") {
            val transactions = ScriptedTransactions { on(FIND) { rows(mapOf("id" to null)) } }
            shouldThrow<IllegalStateException> {
                transactions.read { single(found(ADA)) { row -> row[EMAIL, SqlType.Text] } }
            }
            shouldThrow<IllegalStateException> {
                transactions.read { single(found(ADA)) { row -> row["id", SqlType.Int8] } }
            }
            transactions.read { single(found(ADA)) { row -> row.getOrNull("id", SqlType.Int8) ?: 0L }.bind() } shouldBe
                Outcome.Success(0L)
        }

        test("streams its rows and ends the flow with its failure") {
            val transactions = ScriptedTransactions {
                on(FIND) {
                    rows(mapOf("id" to 1L), mapOf("id" to 2L))
                    times = 1
                }
                on(FIND) { fail(CONFLICT) }
            }
            val ids = transactions.read { rows(found(ADA)) { row -> row["id", SqlType.Int8] }.toList() }
            ids shouldBe Outcome.Success(listOf(1L, 2L))
            transactions.read {
                rows(
                    found(ADA),
                    fetchSize = 1,
                ) { row -> row }.toList()
            } shouldBe Outcome.Failure(CONFLICT)
        }
    }

    context("a failure") {
        test("ends the block when it is bound and rolls the transaction back") {
            val transactions = ScriptedTransactions { on(INSERT) { fail(CONFLICT) } }
            transactions.transaction {
                execute(inserted(ADA)).bind()
                error("never reached")
            } shouldBe Outcome.Failure(CONFLICT)
            transactions.history.single().end shouldBe TransactionEnd.RolledBack
        }

        test("rolls the transaction back even when the block ignores it") {
            val transactions = ScriptedTransactions { on(INSERT) { fail(CONFLICT) } }
            transactions.transaction { execute(inserted(ADA)) } shouldBe Outcome.Failure(CONFLICT)
            transactions.history.single().end shouldBe TransactionEnd.RolledBack
        }

        test("stays inside the savepoint that caught it") {
            val transactions = ScriptedTransactions {
                on(INSERT) { fail(CONFLICT) }
                on(FIND) { rows(mapOf("id" to 1L)) }
            }
            val outcome = transactions.transaction {
                val ignored = savepoint { execute(inserted(ADA)) }
                val bound = savepoint { execute(inserted(ADA)).bind() }
                val kept = savepoint { single(found(ADA)) { row -> row["id", SqlType.Int8] }.bind() }
                listOf(ignored, bound, kept)
            }
            outcome shouldBe Outcome.Success(
                listOf(Outcome.Failure(CONFLICT), Outcome.Failure(CONFLICT), Outcome.Success(1L)),
            )
            transactions.history.single().end shouldBe TransactionEnd.Committed
        }

        test("of another transaction passes through a savepoint and the transaction to its owner") {
            val outer = ScriptedTransactions()
            val other = ScriptedTransactions()
            val caught = outer.transaction {
                val mine = this
                other.transaction {
                    val theirs = this
                    mine.savepoint { with(theirs) { Outcome.Failure(CONFLICT).bind() } }
                }
            }
            caught shouldBe Outcome.Success(Outcome.Failure(CONFLICT))
            val passed = outer.transaction {
                val mine = this
                other.transaction { with(mine) { Outcome.Failure(CONFLICT).bind() } }
            }
            passed shouldBe Outcome.Failure(CONFLICT)
        }

        test("thrown by the block rolls back and passes on") {
            val transactions = ScriptedTransactions()
            shouldThrow<IllegalStateException> { transactions.transaction { error("thrown") } }
            transactions.history.single().end shouldBe TransactionEnd.RolledBack
        }

        test("keeps the first of several in the transaction") {
            val first = DatabaseFailure.Rejected(RejectionKind.CircuitOpen)
            val transactions = ScriptedTransactions {
                on(INSERT) {
                    fail(first)
                    times = 1
                }
                on(INSERT) { fail(CONFLICT) }
                held(KEY)
                failCommit(CONFLICT)
            }
            transactions.transaction {
                execute(inserted(ADA))
                execute(inserted(ADA))
                lock(KEY)
            } shouldBe Outcome.Failure(first)
            transactions.transaction { 1 } shouldBe Outcome.Failure(CONFLICT)
        }

        test("of a commit rolls back the transactions it was scripted for") {
            val transactions = ScriptedTransactions { failCommit(CONFLICT, times = 2) }
            transactions.transaction { FIRST } shouldBe Outcome.Failure(CONFLICT)
            transactions.read { SECOND } shouldBe Outcome.Failure(CONFLICT)
            transactions.transaction { THIRD } shouldBe Outcome.Success(THIRD)
            transactions.history.map { recorded -> recorded.end } shouldContainExactly
                listOf(TransactionEnd.RolledBack, TransactionEnd.RolledBack, TransactionEnd.Committed)
            shouldThrow<IllegalArgumentException> { ScriptedTransactions { failCommit(CONFLICT, times = 0) } }
        }
    }

    context("a batch, a copy and a lock") {
        test("are recorded with what they sent") {
            val transactions = ScriptedTransactions {
                on(INSERT) { affected(1) }
                onCopy(USERS) {
                    affected(2)
                    data("a\nb\n".encodeToByteArray())
                }
                held(LockKey.of("busy"))
            }
            val written = batch(INSERT) {
                add { text(name = EMAIL, value = "a") }
                add { text(name = EMAIL, value = "b") }
            }
            val outcome = transactions.transaction {
                val counts = batch(written).bind()
                val source = Buffer()
                source.write("x\n".encodeToByteArray())
                val copiedIn = copyIn(CopyStatement(USERS), source).bind()
                val sink = Buffer()
                val copiedOut = copyOut(CopyStatement(USERS), sink).bind()
                val isTaken = tryLock(KEY).bind()
                val isBusy = tryLock(LockKey.of("busy")).bind()
                lock(KEY).bind()
                listOf(counts, copiedIn, copiedOut, sink.readByteArray().decodeToString(), isTaken, isBusy)
            }
            outcome shouldBe Outcome.Success(listOf(listOf(1L, 1L), 2L, 2L, "a\nb\n", true, false))
            val recorded = transactions.history.single()
            recorded.statements.map { statement -> statement.values } shouldBe listOf(listOf("a"), listOf("b"))
            recorded.copies.map { copy -> copy.isIn } shouldBe listOf(true, false)
            recorded.copies[0].data.decodeToString() shouldBe "x\n"
            recorded.copies[0].toString() shouldBe "RecordedCopy(table=users, isIn=true, size=2)"
            recorded.locks shouldBe listOf(KEY, LockKey.of("busy"), KEY)
        }

        test("time out on a lock another session holds and fail the copy they were scripted to fail") {
            val transactions = ScriptedTransactions {
                onCopy(USERS) { fail(CONFLICT) }
                held(KEY)
            }
            val timeout = DatabaseFailure.Timeout(kind = TimeoutKind.Lock, phase = Phase.Execute)
            transactions.transaction { lock(KEY) } shouldBe Outcome.Failure(timeout)
            transactions.transaction { copyOut(CopyStatement(USERS), Buffer()) } shouldBe Outcome.Failure(CONFLICT)
            transactions.transaction { copyIn(CopyStatement(USERS), Buffer()) } shouldBe Outcome.Failure(CONFLICT)
        }
    }

    context("a scripted transaction") {
        test("refuses its connection and has no tenant") {
            val transactions = ScriptedTransactions()
            val refused = transactions.transaction {
                tenant shouldBe null
                @OptIn(DavilsInternal::class)
                consumedInput()
                @OptIn(DavilsInternal::class)
                connection { connection -> connection }
            }
            val failure = refused.shouldBeInstanceOf<Outcome.Success<Outcome<*, DatabaseFailure>>>().value
            failure shouldBe Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.NoConnection))
        }
    }
})
