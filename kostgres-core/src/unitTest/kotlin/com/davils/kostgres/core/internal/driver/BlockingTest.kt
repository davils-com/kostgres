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

package com.davils.kostgres.core.internal.driver

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

private const val TIMEOUT_MILLISECONDS: Long = 10_000

private suspend fun <T> blocked(
    cancels: AtomicInteger,
    workers: CoroutineDispatcher = Dispatchers.IO,
    call: () -> T,
): T = blocking(dispatcher = workers, onCancel = { cancels.incrementAndGet() }, call = call)

private suspend fun cancelledWhileRunning(callers: CoroutineDispatcher = Dispatchers.Default): Int {
    val cancels = AtomicInteger(0)
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    coroutineScope {
        val running = async(callers) {
            blocked(cancels) {
                started.countDown()
                release.await()
            }
        }
        runInterruptible { started.await() }
        running.cancel()
        while (cancels.get() == 0) Thread.onSpinWait()
        release.countDown()
        running.join()
    }
    return cancels.get()
}

class BlockingTest : FunSpec({
    timeout = TIMEOUT_MILLISECONDS

    context("a blocking call") {
        test("hands on its result and its failure without counting either as a cancellation") {
            val cancels = AtomicInteger(0)

            blocked(cancels) { 1 } shouldBe 1
            shouldThrow<IllegalStateException> { blocked(cancels) { error("mapper") } }
            cancels.get() shouldBe 0
        }

        test("is interrupted when its caller is cancelled while it runs") {
            cancelledWhileRunning() shouldBe 1
        }
    }
})
