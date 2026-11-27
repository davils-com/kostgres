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

@file:OptIn(ExperimentalAtomicApi::class)
@file:Suppress("ForbiddenImport")

package com.davils.kostgres.core.internal.pool

import com.davils.kore.core.failure.contained
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.Callable
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlin.time.toDuration
import kotlin.time.toDurationUnit

internal class PoolScheduler(
    parent: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    private val timeSource: TimeSource.WithComparableMarks,
) : AbstractExecutorService(),
    ScheduledExecutorService {
    private val job: Job = SupervisorJob(parent.coroutineContext[Job])
    private val scope: CoroutineScope = CoroutineScope(parent.coroutineContext + job + dispatcher)
    private val stopped = AtomicBoolean(false)

    override fun execute(command: Runnable) {
        launched(delay = Duration.ZERO, period = null) { command.run() }
    }

    override fun schedule(command: Runnable, delay: Long, unit: TimeUnit): ScheduledFuture<*> =
        launched(delay = durationOf(delay, unit), period = null) { command.run() }

    override fun <V> schedule(callable: Callable<V>, delay: Long, unit: TimeUnit): ScheduledFuture<V> =
        launched(delay = durationOf(delay, unit), period = null) { callable.call() }

    override fun scheduleAtFixedRate(
        command: Runnable,
        initialDelay: Long,
        period: Long,
        unit: TimeUnit,
    ): ScheduledFuture<*> = launched(delay = durationOf(initialDelay, unit), period = durationOf(period, unit)) {
        command.run()
    }

    override fun scheduleWithFixedDelay(
        command: Runnable,
        initialDelay: Long,
        delay: Long,
        unit: TimeUnit,
    ): ScheduledFuture<*> = launched(delay = durationOf(initialDelay, unit), period = durationOf(delay, unit)) {
        command.run()
    }

    override fun shutdown() {
        stopped.store(true)
    }

    override fun shutdownNow(): MutableList<Runnable> {
        stopped.store(true)
        scope.cancel()
        return mutableListOf()
    }

    override fun isShutdown(): Boolean = stopped.load()

    override fun isTerminated(): Boolean = stopped.load() && job.children.none()

    override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = isTerminated

    private fun <V> launched(delay: Duration, period: Duration?, work: () -> V): ScheduledTask<V> {
        if (stopped.load()) throw RejectedExecutionException(STOPPED)
        val task = ScheduledTask<V>(timeSource.markNow() + delay)
        val running = scope.launch {
            delay(delay)
            repeated(task = task, period = period, work = work)
        }
        task.started(running)
        return task
    }

    private suspend fun <V> repeated(task: ScheduledTask<V>, period: Duration?, work: () -> V) {
        do {
            val result = contained(work)
            result.onFailure(task::failed)
            if (period == null) result.onSuccess(task::completed)
            val isRepeated = period != null && result.isSuccess && !task.isCancelled
            if (isRepeated) delay(period)
        } while (isRepeated)
    }

    private fun durationOf(amount: Long, unit: TimeUnit): Duration = amount.toDuration(unit.toDurationUnit())

    private companion object {
        private const val STOPPED: String = "The scheduler of the pool is shut down"
    }
}
