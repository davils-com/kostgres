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

package com.davils.kostgres.core.internal.node

import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.internal.telemetry.Telemetry
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.replica.ReplicaConfiguration
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.time.Duration

internal class Router(
    val primary: Node,
    val replicas: List<Node>,
    private val configuration: ReplicaConfiguration,
    private val telemetry: Telemetry,
) {
    private val cursor = AtomicInt(0)

    suspend fun route(
        isReadOnly: Boolean,
        preference: ReadPreference,
        after: Position?,
        limit: Duration? = null,
    ): Route {
        val isPrimaryAsked = !isReadOnly || preference == ReadPreference.Primary
        if (isPrimaryAsked) return Route.To(primary)
        return replicated(preference = preference, after = after, limit = limit)
    }

    private suspend fun replicated(preference: ReadPreference, after: Position?, limit: Duration?): Route {
        val replica = candidateOf(after, limit)
        if (replica != null) return Route.To(replica)
        return fallback(preference)
    }

    private suspend fun candidateOf(after: Position?, limit: Duration?): Node? {
        if (after == Position.UNKNOWN) return null
        return chosen(after) ?: awaited(after, limit)
    }

    fun isServing(status: NodeStatus, after: Position? = null): Boolean {
        val lag = status.lag ?: return false
        val isStandby = status.isReachable && status.isReplica && isFresh(status)
        val isCurrent = lag <= configuration.maxLag.bytes && isRecent(lag, status)
        return isStandby && isCurrent && hasReplayed(status.replayed, after)
    }

    private fun isFresh(status: NodeStatus): Boolean {
        val age = status.checkedAt?.elapsedNow()
        return age != null && age <= configuration.checkInterval * STALE_CHECKS
    }

    private fun isRecent(lag: Long, status: NodeStatus): Boolean {
        val delay = status.delay
        val isPrompt = delay != null && delay <= configuration.maxDelay
        return lag == 0L || isPrompt
    }

    private fun hasReplayed(replayed: Position?, after: Position?): Boolean {
        val wanted = after ?: return true
        return replayed != null && replayed >= wanted
    }

    private fun fallback(preference: ReadPreference): Route {
        if (preference == ReadPreference.ReplicaOnly) return Route.Refused(DatabaseFailure.NoReplica)
        telemetry.fellBack()
        return Route.To(primary)
    }

    private fun chosen(after: Position?): Node? {
        val serving = replicas.filter { node -> isServing(node.status.value, after) }
        if (serving.isEmpty()) return null
        return serving[cursor.fetchAndIncrement().mod(serving.size)]
    }

    private suspend fun awaited(after: Position?, limit: Duration?): Node? {
        val wait = minOf(a = configuration.catchUpTimeout, b = limit ?: configuration.catchUpTimeout)
        val isWorthWaiting = after != null && replicas.isNotEmpty() && wait.isPositive()
        if (!isWorthWaiting) return null
        val ready = replicas.map { node -> node.status.filter { status -> isServing(status, after) }.map { node } }
        return withTimeoutOrNull(wait) { ready.merge().first() }
    }

    private companion object {
        private const val STALE_CHECKS: Int = 3
    }
}
