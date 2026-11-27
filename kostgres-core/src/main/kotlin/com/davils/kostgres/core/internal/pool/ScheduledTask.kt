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

import kotlinx.coroutines.Job
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Delayed
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.time.ComparableTimeMark
import kotlin.time.DurationUnit
import kotlin.time.toDuration
import kotlin.time.toDurationUnit

internal class ScheduledTask<V>(private val due: ComparableTimeMark) : ScheduledFuture<V> {
    private val result: CompletableFuture<V> = CompletableFuture()
    private var job: Job? = null

    fun started(running: Job) {
        job = running
        if (result.isCancelled) running.cancel()
    }

    fun completed(value: V) {
        result.complete(value)
    }

    fun failed(failure: Throwable) {
        result.completeExceptionally(failure)
    }

    override fun getDelay(unit: TimeUnit): Long {
        val remaining = -due.elapsedNow()
        return remaining.toLong(unit.toDurationUnit())
    }

    override fun compareTo(other: Delayed): Int {
        val mine = getDelay(TimeUnit.NANOSECONDS)
        return mine.compareTo(other.getDelay(TimeUnit.NANOSECONDS))
    }

    override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
        job?.cancel()
        return result.cancel(mayInterruptIfRunning)
    }

    override fun isCancelled(): Boolean = result.isCancelled

    override fun isDone(): Boolean = result.isDone

    override fun get(): V = result.get()

    override fun get(timeout: Long, unit: TimeUnit): V = result.get(timeout, unit)

    override fun toString(): String = "ScheduledTask(in ${getDelay(
        TimeUnit.MILLISECONDS,
    ).toDuration(DurationUnit.MILLISECONDS)})"
}
