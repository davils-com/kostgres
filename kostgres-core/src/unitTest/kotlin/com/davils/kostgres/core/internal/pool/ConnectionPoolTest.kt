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

package com.davils.kostgres.core.internal.pool

import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.fixture.Issuer
import com.davils.kostgres.core.fixture.ScriptedSession
import com.davils.kostgres.core.fixture.sqlFailure
import com.davils.kostgres.core.internal.connector.ConnectFailure
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val EXHAUSTED: DatabaseFailure = DatabaseFailure.Timeout(TimeoutKind.Borrow, Phase.Admission, BORROW)

private fun refusedOf(borrow: PoolBorrow): DatabaseFailure = borrow.shouldBeInstanceOf<PoolBorrow.Refused>().failure

class ConnectionPoolTest : FunSpec({
    context("a pool") {
        test("refuses a borrow once closed and closes its connections once") {
            val pooled = Pooled()
            pooled.pool.close()
            pooled.pool.close()
            refusedOf(pooled.pool.borrow()) shouldBe DatabaseFailure.Closed
            pooled.api.closed.get() shouldBe 1
            pooled.scope.cancel()
        }

        test("admits one borrow at a time and counts what is in use") {
            val pooled = Pooled()
            val first = pooled.pool.borrow().shouldBeInstanceOf<PoolBorrow.Borrowed>()
            pooled.pool.gauges().inUse shouldBe 1
            refusedOf(pooled.pool.borrow()) shouldBe EXHAUSTED
            pooled.pool.release(first.session, isReusable = false)
            (first.session as ScriptedSession).calls shouldContain "discard"
            pooled.pool.gauges().inUse shouldBe 0
            val second = pooled.pool.borrow().shouldBeInstanceOf<PoolBorrow.Borrowed>()
            pooled.pool.release(second.session, isReusable = true)
            pooled.scope.cancel()
        }

        test("refuses when the credentials cannot be read or the driver gives up") {
            val failing = Pooled(provider = CredentialsProvider { error("the store is down") })
            refusedOf(failing.pool.borrow()) shouldBe DatabaseFailure.Connection(Phase.Connect)
            failing.scope.cancel()
            val silent = Pooled(provider = CredentialsProvider { awaitCancellation() })
            refusedOf(silent.pool.borrow()) shouldBe DatabaseFailure.Connection(Phase.Connect)
            silent.scope.cancel()
            val pooled = Pooled()
            pooled.api.next { DriverOutcome.Failed(DriverFailure.TimedOut("slow")) }
            refusedOf(pooled.pool.borrow()) shouldBe EXHAUSTED
            pooled.api.next { DriverOutcome.Failed(DriverFailure.Broken("down")) }
            refusedOf(pooled.pool.borrow()).shouldBeInstanceOf<DatabaseFailure.Connection>()
            pooled.scope.cancel()
        }

        test("renews the credentials once the server refused the password and tries again") {
            val pooled = Pooled(provider = Issuer(Clock.System))
            pooled.api.next { DriverOutcome.Failed(DriverFailure.Answered(state = "28P01")) }
            pooled.pool.borrow().shouldBeInstanceOf<PoolBorrow.Borrowed>()
            pooled.api.retired.get() shouldBe 1
            pooled.rotations shouldBe listOf(true)
            pooled.scope.cancel()
        }

        test("gives up a borrow that outlasts its timeout and closes the connection it brings late") {
            val late = ScriptedSession()
            val pooled = Pooled()
            pooled.api.next {
                Thread.sleep(BORROW.inWholeMilliseconds * 2)
                DriverOutcome.Done(late)
            }
            refusedOf(pooled.pool.borrow()) shouldBe EXHAUSTED
            withTimeout(5.seconds) {
                while ("close" !in late.calls) delay(10.milliseconds)
            }
            pooled.scope.cancel()
        }

        test("fails a waiting borrow at once when a fresh connect fails") {
            val pooled = Pooled()
            pooled.api.next {
                Thread.sleep(BORROW.inWholeMilliseconds / 2)
                DriverOutcome.Done(ScriptedSession())
            }
            val borrowing = pooled.scope.async { pooled.pool.borrow() }
            delay(20.milliseconds)
            pooled.api.failures.value = ConnectFailure(sequence = 1, cause = sqlFailure("28000"))
            refusedOf(borrowing.await()).shouldBeInstanceOf<DatabaseFailure.Server>()
            pooled.scope.cancel()
        }
    }
})
