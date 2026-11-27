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

package com.davils.kostgres.core.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.PostgresServer
import com.davils.kostgres.fixture.server.Servers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val KEY: LockKey = LockKey.of("kostgres.integration.election")
private val SETTLED = 20.seconds

private fun PostgresServer.killLockHolders(database: String) {
    execute(
        "select pg_terminate_backend(pid) from pg_locks where locktype = 'advisory' and database = " +
            "(select oid from pg_database where datname = '$database')",
    )
}

private fun Database.elect(scope: CoroutineScope): StateFlow<Leadership> {
    val elected = leader(KEY, scope) {
        heartbeat = 200.milliseconds
        retry = 100.milliseconds
        maxRetry = 400.milliseconds
    }
    return checkNotNull(elected.getOrNull())
}

class LockIntegrationTest : FunSpec({
    val server = Servers.secured

    test("lets exactly one of two processes lead and hands over when the leader resigns") {
        val name = server.createDatabase()
        val first = TestDatabases.secured(this, server, name)
        val second = TestDatabases.secured(this, server, name)
        val firstScope = CoroutineScope(coroutineContext + Job())
        val secondScope = CoroutineScope(coroutineContext + Job())
        try {
            val firstState = first.elect(firstScope)
            withTimeout(SETTLED) { firstState.first { state -> state == Leadership.Leader } }
            val secondState = second.elect(secondScope)
            secondState.value shouldBe Leadership.Candidate
            firstScope.cancel()
            withTimeout(SETTLED) { secondState.first { state -> state == Leadership.Leader } }
            withTimeout(SETTLED) { firstState.first { state -> state == Leadership.Resigned } }
        } finally {
            firstScope.cancel()
            secondScope.cancel()
            first.close()
            second.close()
            server.dropDatabase(name)
        }
    }

    test("loses the leadership when its connection is killed and wins it back") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val state = database.elect(scope)
            withTimeout(SETTLED) { state.first { leadership -> leadership == Leadership.Leader } }
            server.killLockHolders(name)
            withTimeout(SETTLED) { state.first { leadership -> leadership == Leadership.Candidate } }
            withTimeout(SETTLED) { state.first { leadership -> leadership == Leadership.Leader } }
        } finally {
            scope.cancel()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("cancels the block of a session lock whose connection broke") {
        val name = server.createDatabase()
        val database = TestDatabases.secured(this, server, name)
        try {
            val locked = CompletableDeferred<Unit>()
            val outcome = withTimeout(SETTLED) {
                val running = async {
                    database.sessionLock(KEY, { heartbeat = 200.milliseconds }) {
                        locked.complete(Unit)
                        awaitCancellation()
                    }
                }
                locked.await()
                server.killLockHolders(name)
                running.await()
            }
            val failure = outcome.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
            failure.shouldBeInstanceOf<DatabaseFailure.Server>().condition shouldBe Condition.AdminShutdown
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }

    test("fails at once when another session holds the lock and no wait was asked for") {
        val name = server.createDatabase()
        val holder = TestDatabases.secured(this, server, name)
        val other = TestDatabases.secured(this, server, name)
        try {
            val held = holder.sessionLock(KEY) {
                other.sessionLock(KEY) { "never" }
            }
            val inner = held.shouldBeInstanceOf<Outcome.Success<Outcome<String, DatabaseFailure>>>().value
            val failure = inner.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
            failure.shouldBeInstanceOf<DatabaseFailure.Timeout>().kind shouldBe TimeoutKind.Lock
        } finally {
            holder.close()
            other.close()
            server.dropDatabase(name)
        }
    }
})
