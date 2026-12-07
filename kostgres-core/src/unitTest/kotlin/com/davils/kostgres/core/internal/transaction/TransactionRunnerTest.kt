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

package com.davils.kostgres.core.internal.transaction

import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.budget.Deadline
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.fixture.FakeAnswer
import com.davils.kostgres.core.fixture.ScriptedPool
import com.davils.kostgres.core.fixture.ScriptedSession
import com.davils.kostgres.core.fixture.failed
import com.davils.kostgres.core.fixture.failedAs
import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.fixture.sqlFailure
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.tenancy.TenancyMode
import com.davils.kostgres.core.tenancy.TenantResolver
import com.davils.kostgres.core.transaction.Isolation
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val HEAD: String = "select pg_current_wal_lsn()::text"
private const val LSN: String = "0/16B3748"
private const val LSN_COLUMN: String = "lsn"
private const val UNIQUE: String = "23505"
private const val SERIALIZATION: String = "40001"
private const val ROLLBACK: String = "rollback"
private const val COMMIT: String = "commit"
private const val DISCARD: String = "discard"
private val SELECT = statement("select 1")
private val BROKEN: DriverOutcome<Unit> = ScriptedSession.failed(DriverFailure.Broken("down"))
private val CONFLICT: DriverOutcome<Unit> = ScriptedSession.failed(DriverFailure.Answered(state = SERIALIZATION))

private fun sessionWith(answer: (String) -> FakeAnswer = { FakeAnswer() }, script: ScriptedSession.() -> Unit = {}) =
    ScriptedSession(connection = fakeConnection(answer)).apply(script)

private fun poolOf(session: ScriptedSession): ScriptedPool = ScriptedPool { session }

private fun conflictedOn(sql: String): FakeAnswer {
    if (sql != SELECT.sql) return FakeAnswer()
    return FakeAnswer(failure = sqlFailure(SERIALIZATION))
}

private val retried: DatabaseBuilder.() -> Unit = {
    resilience {
        attempts = 2
        backoff = fixed(1.milliseconds)
    }
}

private fun headAnswer(sql: String, head: FakeAnswer): FakeAnswer = head.takeIf { sql == HEAD } ?: FakeAnswer()

private fun <T> Outcome<T, DatabaseFailure>.value(): T = shouldBeInstanceOf<Outcome.Success<T>>().value

private suspend fun Database.tracked(): Position? {
    val committed = committed(options = { isPositionTracked = true }) { 1 }
    return committed.value().position
}

private suspend fun joinedWithTimeouts(database: Database): Outcome<Int, DatabaseFailure>? {
    var joined: Outcome<Int, DatabaseFailure>? = null
    database.transaction(options = { isRetried = false }) {
        joined = database.transaction(
            options = {
                statementTimeout = Duration.parse("1s")
                lockTimeout = Duration.parse("500ms")
            },
        ) { 1 }
    }
    return joined
}

class TransactionRunnerTest : FunSpec({
    context("a transaction that cannot start") {
        test("fails on an expired deadline, a missing tenant and a missing replica") {
            scripted(this) { database ->
                database.transaction(options = { deadline = Deadline.after(Duration.ZERO) }) {} shouldBe
                    Outcome.Failure(DatabaseFailure.Timeout(TimeoutKind.Deadline, Phase.Admission))
                database.read(options = { preference = ReadPreference.ReplicaOnly }) {} shouldBe
                    Outcome.Failure(DatabaseFailure.NoReplica)
            }
            scripted(this, configure = {
                tenancy {
                    mode = TenancyMode.Row
                    resolver = TenantResolver { null }
                }
            }) { database ->
                database.transaction {} shouldBe Outcome.Failure(DatabaseFailure.NoTenant)
            }
        }

        test("fails when the pool lends no session and when the session does not begin") {
            val pool = ScriptedPool()
            pool.next { DriverOutcome.Failed(DriverFailure.Broken("down")) }
            scripted(this, primary = pool) { database ->
                val failure = database.transaction(options = { isRetried = false }) {}.failed()
                failure.shouldBeInstanceOf<DatabaseFailure.Connection>()
            }
            val refused = sessionWith { begin = ScriptedSession.failed(DriverFailure.Answered(state = "42501")) }
            scripted(this, primary = poolOf(refused)) { database ->
                database
                    .transaction(options = { isRetried = false }) {}
                    .shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
                refused.calls shouldContain ROLLBACK
                refused.calls shouldNotContain COMMIT
            }
            val ended = sessionWith { begin = ScriptedSession.failed(DriverFailure.Answered(state = "57P01")) }
            scripted(this, primary = poolOf(ended)) { database ->
                database
                    .transaction(options = { isRetried = false }) {}
                    .shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
                ended.calls shouldContain DISCARD
                ended.calls shouldNotContain ROLLBACK
            }
        }
    }

    context("a transaction that fails inside") {
        test("rolls back on a bound failure and on a thrown block") {
            val session = sessionWith(answer = { FakeAnswer(failure = sqlFailure(UNIQUE)) })
            scripted(this, primary = poolOf(session)) { database ->
                val failed = database.transaction(options = { isRetried = false }) { execute(SELECT).bind() }
                failed
                    .failedAs<DatabaseFailure.Server>()
                    .condition shouldBe Condition.UniqueViolation
                shouldThrow<IllegalStateException> { database.transaction { error("thrown") } }
                session.calls.count { call -> call == ROLLBACK } shouldBe 2
                session.calls shouldNotContain COMMIT
            }
        }

        test("throws the session away when its rollback fails") {
            val session = sessionWith(answer = { FakeAnswer(failure = sqlFailure(UNIQUE)) }) { rollback = BROKEN }
            scripted(this, primary = poolOf(session)) { database ->
                database.transaction(options = { isRetried = false }) { execute(SELECT).bind() }
                session.calls shouldContain DISCARD
                session.calls shouldNotContain "close"
            }
        }
    }

    context("the commit of a transaction") {
        test("fails a write it could not finish and retires the pool of a primary that turned read-only") {
            val broken = sessionWith { commit = BROKEN }
            scripted(this, primary = poolOf(broken)) { database ->
                database
                    .transaction(options = { isRetried = false }) { 1 }
                    .shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
            }
            val pool = poolOf(sessionWith { commit = ScriptedSession.failed(DriverFailure.Answered(state = "25006")) })
            scripted(this, primary = pool) { database ->
                database
                    .transaction(options = { isRetried = false }) { 1 }
                    .shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
                pool.retired.get() shouldBe 1
            }
        }

        test("stops retrying once the deadline of the transaction passed") {
            val clock = TestTimeSource()
            val conflicted = sessionWith(answer = ::conflictedOn)
            scripted(this, primary = poolOf(conflicted), configure = retried) { database ->
                val outcome = database.transaction(options = { deadline = Deadline.after(1.seconds, clock) }) {
                    clock += 2.seconds
                    execute(SELECT).bind()
                }
                outcome shouldBe Outcome.Failure(DatabaseFailure.Timeout(TimeoutKind.Deadline, Phase.Admission))
            }
        }

        test("retries a commit only when the server rolled the transaction back") {
            val shutdown = sessionWith { commit = ScriptedSession.failed(DriverFailure.Answered(state = "57P01")) }
            scripted(this, primary = poolOf(shutdown), configure = retried) { database ->
                database.transaction { 1 }.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
                shutdown.calls.count { call -> call == COMMIT } shouldBe 1
            }
            val conflicted = sessionWith { commit = CONFLICT }
            scripted(this, primary = poolOf(conflicted), configure = retried) { database ->
                database.transaction { 1 }.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
                conflicted.calls.count { call -> call == COMMIT } shouldBe 2
            }
        }

        test("keeps a read whose commit broke the connection, but not one the server refused") {
            scripted(this, primary = poolOf(sessionWith { commit = BROKEN })) { database ->
                database.read { 1 } shouldBe Outcome.Success(1)
            }
            val refused = sessionWith { commit = CONFLICT }
            scripted(this, primary = poolOf(refused)) { database ->
                database
                    .read(options = { isRetried = false }) { 1 }
                    .shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
            }
        }

        test("tracks the position of the primary when asked, or marks it unknown") {
            val answered = sessionWith(
                answer = { sql -> headAnswer(sql = sql, head = FakeAnswer(rows = listOf(mapOf(LSN_COLUMN to LSN)))) },
            )
            scripted(this, primary = poolOf(answered)) { database ->
                database.tracked() shouldBe Position.parseOrNull(LSN)
                database.committed { 1 }.value().position shouldBe null
            }
            scripted(this, primary = poolOf(sessionWith())) { database ->
                database.tracked() shouldBe Position.UNKNOWN
            }
            val failing = sessionWith(
                answer = { sql -> headAnswer(sql = sql, head = FakeAnswer(failure = sqlFailure("57014"))) },
            )
            scripted(this, primary = poolOf(failing)) { database ->
                database.tracked() shouldBe Position.UNKNOWN
            }
        }
    }

    context("a transaction inside another") {
        test("joins a compatible one and refuses one that writes in a read or isolates more strictly") {
            scripted(this) { database ->
                database.transaction { database.read { 1 }.bind() } shouldBe Outcome.Success(1)
                database.read { database.transaction { 1 } } shouldBe
                    Outcome.Success(Outcome.Failure(DatabaseFailure.Incompatible(IncompatibleReason.WriteInRead)))
                database.transaction {
                    database.transaction(
                        options = { isolation = Isolation.Serializable },
                    ) { 1 }
                } shouldBe
                    Outcome.Success(
                        Outcome.Failure(DatabaseFailure.Incompatible(IncompatibleReason.StricterIsolation)),
                    )
            }
        }

        test("passes on the failure of the transaction it joins and of tightening its limits") {
            val failing = sessionWith(answer = { FakeAnswer(failure = sqlFailure(UNIQUE)) })
            scripted(this, primary = poolOf(failing)) { database ->
                val inner = database.transaction(options = { isRetried = false }) {
                    execute(SELECT)
                    database.transaction { 1 }
                }
                inner.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
            }
            val unsettled = sessionWith { settings = BROKEN }
            scripted(this, primary = poolOf(unsettled)) { database ->
                joinedWithTimeouts(database).shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>()
            }
        }
    }
})
