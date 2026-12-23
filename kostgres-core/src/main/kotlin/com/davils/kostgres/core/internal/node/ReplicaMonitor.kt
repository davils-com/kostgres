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

package com.davils.kostgres.core.internal.node

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.BackgroundLoop
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.internal.telemetry.Telemetry
import com.davils.kostgres.core.replica.Position
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import java.sql.Connection
import java.sql.ResultSet
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

@OptIn(DavilsInternal::class)
internal class ReplicaMonitor(
    private val router: Router,
    private val queries: NodeQueries,
    private val telemetry: Telemetry,
    private val loop: BackgroundLoop,
    private val interval: Duration,
    private val timeSource: TimeSource,
) {
    suspend fun run() {
        while (currentCoroutineContext().isActive) {
            loop.attempt { check() }
            delay(interval)
        }
    }

    suspend fun check() {
        val head = probed(router.primary, ::headOf).getOrNull()
        router.replicas.forEach { replica -> examined(replica, head) }
    }

    private suspend fun <T> probed(node: Node, question: (Connection) -> T): Outcome<T, DatabaseFailure> =
        withTimeoutOrNull(interval) { queries.ask(node, question) } ?: UNANSWERED

    private suspend fun examined(replica: Node, head: Position?) {
        val hasServed = router.isServing(replica.status.value)
        val status = statusOf(probed(replica, ::replayOf), head)
        replica.report(status)
        val isServing = router.isServing(status)
        if (hasServed != isServing) telemetry.replica(replica.name, isServing)
    }

    private fun statusOf(answer: Outcome<Replay, *>, head: Position?): NodeStatus = when (answer) {
        is Outcome.Failure -> NodeStatus(isReachable = false, isChecked = true, checkedAt = timeSource.markNow())
        is Outcome.Success -> standby(answer.value, head)
    }

    private fun standby(replay: Replay, head: Position?): NodeStatus {
        val checkedAt = timeSource.markNow()
        val replayed = replay.position
            ?: return NodeStatus(isReachable = true, isReplica = false, isChecked = true, checkedAt = checkedAt)
        val lag = head?.let { written -> (written.value - replayed.value).coerceAtLeast(0) }
        return NodeStatus(
            isReachable = true,
            isReplica = true,
            replayed = replayed,
            lag = lag,
            delay = replay.delay,
            isChecked = true,
            checkedAt = checkedAt,
        )
    }

    private fun headOf(connection: Connection): Position? = connection.createStatement().use { statement ->
        statement.executeQuery(PRIMARY_POSITION).use { rows ->
            val head = rows.takeIf { found -> found.next() }?.getString(1)
            head?.let(Position::parseOrNull)
        }
    }

    private fun replayOf(connection: Connection): Replay = connection.createStatement().use { statement ->
        statement.executeQuery(REPLAY_POSITION).use { rows ->
            val found = rows.takeIf { answered -> answered.next() }
            found?.let(::replayIn) ?: Replay(position = null, delay = null)
        }
    }

    private fun replayIn(rows: ResultSet): Replay {
        val position = rows.getString(1)?.let(Position::parseOrNull)
        val milliseconds = rows.getLong(2).takeUnless { rows.wasNull() }
        return Replay(position = position, delay = milliseconds?.milliseconds)
    }

    private data class Replay(val position: Position?, val delay: Duration?)

    companion object {
        private val UNANSWERED: Outcome<Nothing, DatabaseFailure> =
            Outcome.Failure(DatabaseFailure.Timeout(TimeoutKind.Statement, Phase.Execute))
        const val PRIMARY_POSITION: String = "select pg_current_wal_lsn()::text"
        const val REPLAY_POSITION: String =
            "select case when pg_is_in_recovery() then pg_last_wal_replay_lsn()::text end, " +
                "case when pg_is_in_recovery() then " +
                "(extract(epoch from now() - pg_last_xact_replay_timestamp()) * 1000)::bigint end"
    }
}
