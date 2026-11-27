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

package com.davils.kostgres.core.internal.transaction

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.fixture.FakeAnswer
import com.davils.kostgres.core.fixture.ScriptedPool
import com.davils.kostgres.core.fixture.ScriptedSession
import com.davils.kostgres.core.fixture.failed
import com.davils.kostgres.core.fixture.failedAs
import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.proxyOf
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.fixture.sqlFailure
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.toList
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet

private const val SELECT: String = "select id from t"
private const val FAILING: String = "select broken"
private const val UNIQUE: String = "23505"
private const val ENDED: String = "57P01"

private fun answered(vararg failing: Pair<String, String>): (String) -> FakeAnswer = { sql ->
    val state = failing.firstOrNull { (prefix, _) -> sql.startsWith(prefix) }?.second
    state?.let { found -> FakeAnswer(failure = sqlFailure(found)) } ?: FakeAnswer(rows = listOf(mapOf("id" to 1L)))
}

private fun poolAnswering(answer: (String) -> FakeAnswer): ScriptedPool {
    val session = ScriptedSession(connection = fakeConnection(answer))
    return ScriptedPool { session }
}

private fun endless(): Connection {
    val rows = proxyOf(ResultSet::class.java, mapOf("next" to { _ -> true }, "getLong" to { _ -> 1L }))
    val prepared = proxyOf(PreparedStatement::class.java, mapOf("executeQuery" to { _ -> rows }))
    return proxyOf(Connection::class.java, mapOf("prepareStatement" to { _ -> prepared }))
}

private suspend fun Transaction.nested(depth: Int): Outcome<Int, DatabaseFailure> {
    if (depth == 0) return Outcome.Success(0)
    return savepoint { nested(depth - 1).bind() }
}

class RunningTransactionTest : FunSpec({
    context("the statements of a transaction") {
        test("fail a query, a result too large and every statement after a failure") {
            scripted(this, primary = poolAnswering(answered(FAILING to UNIQUE))) { database ->
                database.transaction(options = { isRetried = false }) {
                    query(statement(FAILING)) { row -> row }.failedAs<DatabaseFailure.Server>()
                    val later = execute(statement(SELECT))
                    later.failedAs<DatabaseFailure.Server>()
                }
            }
            scripted(this, primary = ScriptedPool { ScriptedSession(connection = endless()) }) { database ->
                val outcome = database.read(options = { isRetried = false }) {
                    query(statement(SELECT)) { row -> row["id", SqlType.Int8] }.bind()
                }
                outcome shouldBe Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.ResultTooLarge))
            }
        }

        test("stream with the fetch size of the database or their own and refuse one out of range") {
            scripted(this, primary = poolAnswering(answered())) { database ->
                val streamed = database.read {
                    val own = rows(statement(SELECT), fetchSize = 1) { row -> row["id", SqlType.Int8] }.toList()
                    val default = rows(statement(SELECT)) { row -> row["id", SqlType.Int8] }.toList()
                    shouldThrow<IllegalArgumentException> { rows(statement(SELECT), fetchSize = 0) { row -> row } }
                    shouldThrow<IllegalArgumentException> {
                        rows(statement(SELECT), fetchSize = Limits.MAX_FETCH_SIZE + 1) { row -> row }
                    }
                    own + default
                }
                streamed shouldBe Outcome.Success(listOf(1L, 1L))
            }
        }

        test("are traced when the telemetry asks, and lend the guarded connection") {
            scripted(
                this,
                primary = poolAnswering(answered(FAILING to UNIQUE)),
                configure = { telemetry { isStatementTraced = true } },
            ) { database ->
                database.transaction(options = { isRetried = false }) {
                    execute(statement(SELECT)).bind() shouldBe 0L
                    consumedInput()
                    connection { connection -> connection.isClosed }.bind() shouldBe false
                    execute(statement(FAILING)).failedAs<DatabaseFailure.Server>()
                }
            }
        }
    }

    context("a savepoint") {
        test("is refused past the deepest nesting") {
            scripted(this, primary = poolAnswering(answered())) { database ->
                val deepest = database.transaction { nested(Limits.MAX_SAVEPOINT_DEPTH).bind() }
                deepest shouldBe Outcome.Success(0)
                val deeper = database.transaction(options = { isRetried = false }) {
                    nested(Limits.MAX_SAVEPOINT_DEPTH + 1).bind()
                }
                deeper.failed() shouldBe DatabaseFailure.Unsupported(UnsupportedReason.SavepointDepth)
            }
        }

        test("contains a failure that was not bound and lets the transaction go on") {
            scripted(this, primary = poolAnswering(answered(FAILING to UNIQUE))) { database ->
                val outcome = database.transaction(options = { isRetried = false }) {
                    val inner = savepoint { execute(statement(FAILING)) }
                    inner.failedAs<DatabaseFailure.Server>()
                    execute(statement(SELECT)).bind()
                }
                outcome shouldBe Outcome.Success(0L)
            }
        }

        test("fails when it cannot be set, released or rolled back to") {
            scripted(this, primary = poolAnswering(answered("savepoint" to UNIQUE))) { database ->
                database
                    .transaction(
                        options = { isRetried = false },
                    ) { savepoint { 1 } }
                    .failedAs<DatabaseFailure.Server>()
            }
            scripted(this, primary = poolAnswering(answered("release" to UNIQUE))) { database ->
                database
                    .transaction(
                        options = { isRetried = false },
                    ) { savepoint { 1 }.bind() }
                    .failedAs<DatabaseFailure.Server>()
            }
            val unrevertable = answered(FAILING to UNIQUE, "rollback to" to UNIQUE)
            scripted(this, primary = poolAnswering(unrevertable)) { database ->
                val outcome = database.transaction(options = { isRetried = false }) {
                    savepoint { execute(statement(FAILING)).bind() }
                    execute(statement(SELECT)).bind()
                }
                outcome.failedAs<DatabaseFailure.Server>()
            }
        }

        test("rolls back to itself when its block throws, so the transaction keeps none of its work") {
            val seen = mutableListOf<String>()
            val recording: (String) -> FakeAnswer = { sql ->
                seen += sql
                answered()(sql)
            }
            scripted(this, primary = poolAnswering(recording)) { database ->
                val outcome = database.transaction(options = { isRetried = false }) {
                    shouldThrow<IllegalStateException> {
                        savepoint<Unit> {
                            execute(statement(SELECT)).bind()
                            error("thrown")
                        }
                    }
                    execute(statement(SELECT)).bind()
                }
                outcome shouldBe Outcome.Success(0L)
                seen.filter { sql -> sql.startsWith("rollback to") } shouldBe
                    listOf("rollback to savepoint kostgres_savepoint_1")
            }
        }

        test("cannot save a transaction whose connection broke") {
            scripted(this, primary = poolAnswering(answered(FAILING to ENDED))) { database ->
                val outcome = database.transaction(options = { isRetried = false }) {
                    savepoint { execute(statement(FAILING)).bind() }.failed()
                    execute(statement(SELECT))
                }
                outcome.failed()
            }
        }
    }
})
