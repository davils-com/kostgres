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

package com.davils.kostgres.core.internal.resilience

import com.davils.kontinuity.bulkhead.bulkheadConfig
import com.davils.kontinuity.circuitbreaker.circuitBreakerConfig
import com.davils.kontinuity.circuitbreaker.countBased
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kontinuity.core.environment
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.fixture.configured
import com.davils.kostgres.core.resilience.ResilienceBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.milliseconds

private const val ATTEMPTS: Int = 3
private val broken: Attempt.Failed = Attempt.Failed(DatabaseFailure.Connection(Phase.Connect), isReplayable = true)

private fun attemptOf(calls: Int): Attempt<Int> {
    if (calls < ATTEMPTS) return broken
    return Attempt.Succeeded(calls)
}

private fun TestScope.guardOf(configure: ResilienceBuilder.() -> Unit): Guard {
    val configuration = configured { resilience(configure) }
    val environment = environment {
        timeSource = testScheduler.timeSource
        scope(backgroundScope)
    }
    return Guard(configuration.resilience, "orders", environment)
}

@OptIn(ExperimentalCoroutinesApi::class)
class GuardTest : FunSpec({
    context("the retry of a transaction") {
        test("tries a failure the server rolled back again until it succeeds") {
            runTest {
                var calls = 0
                val guard = guardOf {
                    attempts = ATTEMPTS
                    backoff = fixed(1.milliseconds)
                }
                val outcome = guard.run(isRetried = true) {
                    calls++
                    attemptOf(calls)
                }

                outcome shouldBe Outcome.Success(ATTEMPTS)
            }
        }

        test("tries only once when the call is not retried or its input cannot be replayed") {
            runTest {
                var calls = 0
                val guard = guardOf { attempts = ATTEMPTS }
                guard.run(isRetried = false) {
                    calls++
                    broken
                } shouldBe Outcome.Failure(broken.failure)
                guard.run(isRetried = true) {
                    calls++
                    Attempt.Failed(broken.failure, isReplayable = false)
                }

                calls shouldBe 2
            }
        }
    }

    context("the circuit breaker") {
        test("opens after faults of the server and rejects calls until it closes again") {
            runTest {
                val guard = guardOf {
                    attempts = 1
                    circuitBreaker = circuitBreakerConfig {
                        slidingWindow = countBased(2)
                        minimumNumberOfCalls = 2
                    }
                }
                repeat(2) { guard.run(isRetried = false) { broken } }

                guard.run(isRetried = false) { Attempt.Succeeded(1) } shouldBe
                    Outcome.Failure(DatabaseFailure.Rejected(RejectionKind.CircuitOpen))
                checkNotNull(guard.breaker).state.isPermitting shouldBe false
            }
        }
    }

    context("the bulkhead") {
        test("rejects a call while the transactions it admits are all running") {
            runTest {
                val guard = guardOf {
                    bulkhead = bulkheadConfig { maxConcurrentCalls = 1 }
                }
                val held = CompletableDeferred<Unit>()
                val first = async {
                    guard.run(isRetried = false) {
                        held.await()
                        Attempt.Succeeded(1)
                    }
                }
                runCurrent()

                guard.run(isRetried = false) { Attempt.Succeeded(2) } shouldBe
                    Outcome.Failure(DatabaseFailure.Rejected(RejectionKind.Saturated))
                held.complete(Unit)
                first.await() shouldBe Outcome.Success(1)
            }
        }
    }
})
