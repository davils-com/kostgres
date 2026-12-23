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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration.Companion.milliseconds

private const val PERIOD: Long = 100
private const val ANSWER: Int = 42
private const val FAILING_RUN: Int = 2
private const val REPEATED_RUNS: Int = 3

private fun TestScope.scheduler(): PoolScheduler =
    PoolScheduler(backgroundScope, StandardTestDispatcher(testScheduler), testScheduler.timeSource)

@OptIn(ExperimentalAtomicApi::class, ExperimentalCoroutinesApi::class)
class PoolSchedulerTest : FunSpec({
    context("a delayed task") {
        test("runs once its delay has passed, on the dispatcher of the database") {
            runTest {
                val runs = AtomicInt(0)
                val task = scheduler().schedule({ runs += 1 }, PERIOD, TimeUnit.MILLISECONDS)

                task.getDelay(TimeUnit.MILLISECONDS) shouldBe PERIOD
                advanceTimeBy((PERIOD - 1).milliseconds)
                runs.load() shouldBe 0
                advanceTimeBy(2.milliseconds)
                runs.load() shouldBe 1
                task.isDone shouldBe true
            }
        }

        test("hands back the value of a callable and the failure of a task") {
            runTest {
                val scheduler = scheduler()
                val value = scheduler.schedule(Callable { ANSWER }, 0, TimeUnit.MILLISECONDS)
                val failing = scheduler.schedule(Callable<Int> { error("boom") }, 0, TimeUnit.MILLISECONDS)
                runCurrent()

                runInterruptible { value.get() } shouldBe ANSWER
                shouldThrow<ExecutionException> { runInterruptible { failing.get() } }
            }
        }

        test("never runs once it was cancelled") {
            runTest {
                val runs = AtomicInt(0)
                val task = scheduler().schedule({ runs += 1 }, PERIOD, TimeUnit.MILLISECONDS)

                task.cancel(false) shouldBe true
                advanceTimeBy((PERIOD * 2).milliseconds)
                runs.load() shouldBe 0
                task.isCancelled shouldBe true
            }
        }
    }

    context("a repeated task") {
        test("runs again after every delay until it is cancelled") {
            runTest {
                val runs = AtomicInt(0)
                val task = scheduler().scheduleWithFixedDelay(
                    command = { runs += 1 },
                    initialDelay = 0,
                    delay = PERIOD,
                    unit = TimeUnit.MILLISECONDS,
                )
                runCurrent()
                advanceTimeBy((PERIOD * 2 + 1).milliseconds)

                runs.load() shouldBe REPEATED_RUNS
                task.cancel(false)
                advanceTimeBy((PERIOD * 2).milliseconds)
                runs.load() shouldBe REPEATED_RUNS
            }
        }

        test("stops after the first failure, as a scheduled executor does") {
            runTest {
                val runs = AtomicInt(0)
                val task = scheduler().scheduleAtFixedRate(
                    command = { check(runs.incrementAndFetch() < FAILING_RUN) },
                    initialDelay = 0,
                    period = PERIOD,
                    unit = TimeUnit.MILLISECONDS,
                )
                advanceTimeBy((PERIOD * REPEATED_RUNS * 2).milliseconds)

                runs.load() shouldBe FAILING_RUN
                task.isDone shouldBe true
            }
        }
    }

    context("a shut down scheduler") {
        test("refuses new tasks and ends the tasks it holds") {
            runTest {
                val runs = AtomicInt(0)
                val scheduler = scheduler()
                scheduler.schedule({ runs.incrementAndFetch() }, PERIOD, TimeUnit.MILLISECONDS)
                scheduler.shutdownNow()
                advanceTimeBy((PERIOD * 2).milliseconds)

                runs.load() shouldBe 0
                scheduler.isShutdown shouldBe true
                scheduler.isTerminated shouldBe true
                shouldThrow<RejectedExecutionException> { scheduler.execute {} }
            }
        }
    }
})
