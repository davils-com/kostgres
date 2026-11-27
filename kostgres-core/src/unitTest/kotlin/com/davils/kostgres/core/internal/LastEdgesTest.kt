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

package com.davils.kostgres.core.internal

import com.davils.kollect.core.health.Health
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.fixture.Cluster
import com.davils.kostgres.core.fixture.FakeAnswer
import com.davils.kostgres.core.fixture.Issuer
import com.davils.kostgres.core.fixture.ScriptedPool
import com.davils.kostgres.core.fixture.ScriptedSession
import com.davils.kostgres.core.fixture.USER
import com.davils.kostgres.core.fixture.configured
import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.proxyOf
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.fixture.sqlFailure
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.driver.JdbcFailures
import com.davils.kostgres.core.internal.node.HealthJudge
import com.davils.kostgres.core.internal.node.ReplicaMonitor
import com.davils.kostgres.core.internal.pool.HikariSettings
import com.davils.kostgres.core.internal.pool.PoolScheduler
import com.davils.kostgres.core.internal.session.JdbcSession
import com.davils.kostgres.core.internal.session.SessionBegin
import com.davils.kostgres.core.internal.statement.NamedSql
import com.davils.kostgres.core.internal.transaction.TransactionState
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.transaction.Commit
import com.davils.kostgres.core.transaction.Isolation
import com.davils.kostgres.testing.pki.TestPki
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import org.postgresql.util.PSQLException
import org.postgresql.util.ServerErrorMessage
import java.sql.SQLTransientConnectionException
import javax.sql.DataSource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val NUL: String = "\u0000"
private const val LEAK_MILLISECONDS: Long = 3_000
private const val HEAD: String = "select pg_current_wal_lsn()::text"

class LastEdgesTest : FunSpec({
    test("a refused login whose credentials cannot be renewed stays refused") {
        val issuer = Issuer(Clock.System)
        val pool = ScriptedPool()
        pool.next {
            issuer.isFailing = true
            DriverOutcome.Failed(DriverFailure.Answered(state = "28P01"))
        }
        scripted(this, primary = pool, configure = { credentials = issuer }) { database ->
            database.transaction(options = { isRetried = false }) {}.shouldBeInstanceOf<Outcome.Failure<*>>()
        }
    }

    test("the health of a database with two client identities follows the one that expires first") {
        val pki = TestPki.shared
        val context = pki.context { identities = listOf(pki.client(USER), pki.client("other")) }
        val cluster = Cluster(statuses = emptyList(), maxLag = 1)
        val judge = HealthJudge(
            primary = cluster.primary,
            replicas = emptyList(),
            router = cluster.router,
            breaker = null,
            tls = context,
            clock = Clock.System,
        )
        judge.judged(isClosed = false) shouldBe Health.Up
    }

    test("small values handle what is absent") {
        Commit(null, position = null).hashCode() shouldBe Commit(null, position = null).hashCode()
        val state = TransactionState()
        state.poison()
        state.recover()
        state.isPoisoned shouldBe true
        val timedOut = SQLTransientConnectionException("timed out", IllegalStateException("not SQL"))
        JdbcFailures.ofBorrow(timedOut) shouldBe DriverFailure.TimedOut("timed out")
        NamedSql.parse("::a, a::b, :c::d, x ::e").names shouldBe listOf("c")
        val failover = DatabaseBuilder()
        failover.endpoint {
            database = "db"
            failover("replica.internal", Port(0))
        }
        failover.validate().isValid shouldBe false
    }

    test("an error of the server carries its constraint, table, column and message") {
        val fields = listOf("SERROR", "C23505", "Mduplicate", "nusers_email", "tusers", "cemail")
        val message = ServerErrorMessage(fields.joinToString(separator = NUL, postfix = NUL))
        val answered = JdbcFailures.of(PSQLException(message)).shouldBeInstanceOf<DriverFailure.Answered>()
        answered.constraint shouldBe "users_email"
        answered.table shouldBe "users"
        answered.column shouldBe "email"
        answered.reason shouldBe "duplicate"
        val silent = ServerErrorMessage(listOf("SERROR", "C23505").joinToString(separator = NUL, postfix = NUL))
        val unexplained = JdbcFailures.of(PSQLException(silent)).shouldBeInstanceOf<DriverFailure.Answered>()
        unexplained.constraint shouldBe null
    }

    test("a session of the driver applies the settings of its transaction") {
        val session = JdbcSession(connection = fakeConnection(), evict = {})
        val settings = mapOf("statement_timeout" to "1000")
        session.begin(SessionBegin(Isolation.ReadCommitted, isReadOnly = false, settings = settings)) shouldBe
            DriverOutcome.Done(Unit)
        session.settings(settings) shouldBe DriverOutcome.Done(Unit)
        session.settings(emptyMap()) shouldBe DriverOutcome.Done(Unit)
    }

    test("the settings of HikariCP carry the leak detection") {
        val dispatcher: CoroutineDispatcher = StandardTestDispatcher()
        val scope = CoroutineScope(Job())
        val scheduler = PoolScheduler(scope, dispatcher, TimeSource.Monotonic)
        val pool = configured { pool { leakDetection = 3.seconds } }.pool
        val source = com.davils.kostgres.core.fixture
            .proxyOf(DataSource::class.java, emptyMap())
        HikariSettings
            .of(name = "unit", configuration = pool, source = source, scheduler = scheduler)
            .leakDetectionThreshold shouldBe LEAK_MILLISECONDS
        scope.cancel()
    }

    test("a replica whose lag is unknown serves no reads and a read after a position falls back") {
        val failingHead: (String) -> FakeAnswer = { sql ->
            val replay = FakeAnswer(rows = listOf(mapOf("position" to "0/18", "delay" to 1L)))
            FakeAnswer(failure = sqlFailure("57014")).takeIf { sql == HEAD }
                ?: replay.takeIf { sql == ReplicaMonitor.REPLAY_POSITION }
                ?: FakeAnswer()
        }
        val pool = ScriptedPool { ScriptedSession(connection = fakeConnection(failingHead)) }
        scripted(
            scope = this,
            primary = pool,
            replicas = listOf(ScriptedPool { ScriptedSession(connection = fakeConnection(failingHead)) }),
            replicaOptions = {
                checkInterval = 100.milliseconds
                catchUpTimeout = 50.milliseconds
            },
        ) { database ->
            delay(300.milliseconds)
            database.read(options = { preference = ReadPreference.ReplicaOnly }) { 1 } shouldBe
                Outcome.Failure(DatabaseFailure.NoReplica)
            val after = database.read(options = {
                preference = ReadPreference.ReplicaPreferred
                this.after = Position.parseOrNull("0/1")
            }) { 1 }
            after shouldBe Outcome.Success(1)
        }
    }
})
