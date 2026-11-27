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

package com.davils.kostgres.core.internal.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.fixture.LockServer
import com.davils.kostgres.core.fixture.ScriptedPool
import com.davils.kostgres.core.fixture.ScriptedSession
import com.davils.kostgres.core.fixture.failedAs
import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.lock.Leadership
import com.davils.kostgres.core.lock.LockKey
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val REFUSALS: Int = 3
private val KEY: LockKey = LockKey.of("jobs")
private val SETTLED = 5.seconds

private fun poolOf(server: LockServer): ScriptedPool =
    ScriptedPool { ScriptedSession(connection = fakeConnection(server::answer)) }

private fun Database.elected(scope: CoroutineScope): StateFlow<Leadership> {
    val leadership = leader(KEY, scope) {
        heartbeat = 20.milliseconds
        retry = 10.milliseconds
        maxRetry = 40.milliseconds
    }
    return leadership.shouldBeInstanceOf<Outcome.Success<StateFlow<Leadership>>>().value
}

private suspend fun StateFlow<Leadership>.reaches(leadership: Leadership) {
    withTimeout(SETTLED) { first { current -> current == leadership } }
}

class LocksTest : FunSpec({
    context("an election") {
        test("leads while its lock is free, steps down when the connection breaks and leads again") {
            val server = LockServer()
            val scope = CoroutineScope(Job())
            scripted(this, primary = poolOf(server)) { database ->
                val leadership = database.elected(scope)
                leadership.reaches(Leadership.Leader)
                server.isFree.set(false)
                server.isBroken.set(true)
                leadership.reaches(Leadership.Candidate)
                delay(100.milliseconds)
                leadership.value shouldBe Leadership.Candidate
                server.isBroken.set(false)
                server.isFree.set(true)
                leadership.reaches(Leadership.Leader)
            }
            scope.cancel()
        }

        test("keeps trying while the pool lends nothing or the lock is refused, and resigns once closed") {
            val server = LockServer()
            server.isRefusing.set(true)
            val pool = poolOf(server)
            repeat(REFUSALS) { pool.next { DriverOutcome.Failed(DriverFailure.Broken("down")) } }
            val scope = CoroutineScope(Job())
            scripted(this, primary = pool) { database ->
                val leadership = database.elected(scope)
                delay(100.milliseconds)
                leadership.value shouldBe Leadership.Candidate
                server.isRefusing.set(false)
                leadership.reaches(Leadership.Leader)
                database.close()
                server.isBroken.set(true)
                leadership.reaches(Leadership.Resigned)
            }
            scope.cancel()
        }
    }

    context("a session lock") {
        test("waits until the lock is free and times out when it stays taken") {
            val server = LockServer()
            server.isFree.set(false)
            scripted(this, primary = poolOf(server)) { database ->
                val timedOut = database.sessionLock(KEY, options = { wait = 100.milliseconds }) { 1 }
                timedOut.failedAs<DatabaseFailure.Timeout>().kind shouldBe TimeoutKind.Lock
                val freeing = launch {
                    delay(50.milliseconds)
                    server.isFree.set(true)
                }
                database.sessionLock(KEY, options = { wait = 2.seconds }) { 2 } shouldBe Outcome.Success(2)
                freeing.join()
            }
        }

        test("fails when the lock is refused or the pool lends nothing") {
            val server = LockServer()
            server.isRefusing.set(true)
            val pool = poolOf(server)
            scripted(this, primary = pool) { database ->
                database.sessionLock(KEY) { 1 }.failedAs<DatabaseFailure.Server>()
                pool.next { DriverOutcome.Failed(DriverFailure.Broken("down")) }
                database.sessionLock(KEY) { 1 }.failedAs<DatabaseFailure.Connection>()
            }
        }
    }
})
