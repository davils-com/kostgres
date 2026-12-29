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

package com.davils.kostgres.core.internal.telemetry

import com.davils.kollect.core.Family
import com.davils.kollect.core.meter.Gauge
import com.davils.kollect.core.trace.Span
import com.davils.kollect.core.trace.SpanKind
import com.davils.kollect.core.trace.SpanOutcome
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.kheck.Logger
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.FailureClass
import com.davils.kostgres.core.internal.pool.PoolGauges
import com.davils.kostgres.core.telemetry.DatabaseEvent
import com.davils.kostgres.core.telemetry.TelemetryConfiguration
import kotlin.time.Duration
import kotlin.time.DurationUnit

internal class Telemetry(
    private val database: String,
    private val configuration: TelemetryConfiguration,
    private val server: String,
    logger: Logger = Logger.None,
) {
    private val log: DatabaseLog = DatabaseLog(logger)
    private val meters: Meters? = configuration.meters?.let(::Meters)
    private val emitter: Emitter<DatabaseEvent>? = configuration.events?.let { bus ->
        Emitter(bus, DatabaseEvent.TOPIC)
    }

    val isMetered: Boolean get() = meters != null

    val isStatementTraced: Boolean get() = configuration.isStatementTraced

    fun transaction(operation: String, isReadOnly: Boolean): Span {
        val span = configuration.tracer.start(operation, SpanKind.Client)
        span.attribute(key = SYSTEM, value = POSTGRESQL)
        span.attribute(key = NAMESPACE, value = database)
        span.attribute(key = OPERATION, value = operation)
        span.attribute(key = ACCESS, value = kindOf(isReadOnly))
        span.attribute(key = SERVER, value = server)
        return span
    }

    fun statement(kind: String): Span? {
        if (!configuration.isStatementTraced) return null
        val span = configuration.tracer.start(STATEMENT_SPAN, SpanKind.Client)
        span.attribute(key = SYSTEM, value = POSTGRESQL)
        span.attribute(key = SUMMARY, value = kind)
        return span
    }

    fun ended(span: Span, failure: DatabaseFailure?) {
        if (failure == null) return span.end(SpanOutcome.Ok)
        span.attribute(key = FAILURE, value = failure.toString())
        span.end(SpanOutcome.Error)
    }

    fun finished(operation: String, isReadOnly: Boolean, failure: DatabaseFailure?, duration: Duration) {
        val kind = kindOf(isReadOnly)
        val outcome = outcomeOf(failure)
        meters?.run {
            transactions.with(database, kind, outcome).increment()
            this.duration.with(database, kind, outcome).record(duration)
        }
        val threshold = configuration.slowTransaction ?: return
        if (duration <= threshold) return
        meters?.run { slow.with(database).increment() }
        report(DatabaseEvent.SlowTransaction(database, operation, duration))
    }

    fun retried() {
        meters?.run { retries.with(database).increment() }
    }

    fun waited(node: String, duration: Duration) {
        meters?.run { borrowWait.with(database, node).record(duration) }
    }

    fun opened(node: String, duration: Duration, version: String) {
        meters?.run { connects.with(database, node, OPENED).record(duration) }
        report(DatabaseEvent.Connected(database = database, node = node, serverVersion = version))
    }

    fun unopened(node: String, duration: Duration, failure: DatabaseFailure) {
        meters?.run { connects.with(database, node, FAILED).record(duration) }
        report(DatabaseEvent.ConnectFailed(database = database, node = node, failure = failure))
    }

    fun discarded(node: String, failure: DatabaseFailure?) {
        meters?.run { discarded.with(database, node).increment() }
        report(DatabaseEvent.ConnectionDiscarded(database, node, failure))
    }

    fun fellBack() {
        meters?.run { fallbacks.with(database).increment() }
    }

    fun rotated(isRefused: Boolean) {
        meters?.run { rotations.with(database, isRefused.toString()).increment() }
        report(DatabaseEvent.CredentialsRotated(database, isRefused))
    }

    fun tlsRotated() {
        report(DatabaseEvent.TlsRotated(database))
    }

    fun replica(node: String, isServing: Boolean) {
        report(DatabaseEvent.ReplicaChanged(database, node, isServing))
    }

    fun leadership(election: String, isLeading: Boolean) {
        report(DatabaseEvent.LeadershipChanged(database, election, isLeading))
    }

    fun closed() {
        report(DatabaseEvent.Closed(database))
    }

    fun pools(gauges: Map<String, PoolGauges>) {
        val family = meters?.pools ?: return
        gauges.forEach { (node, pool) ->
            family.with(database, node, IN_USE).set(pool.inUse.toDouble())
            family.with(database, node, IDLE).set(pool.idle.toDouble())
            family.with(database, node, OPEN).set(pool.open.toDouble())
            family.with(database, node, WAITING).set(pool.waiting.toDouble())
        }
    }

    fun lag(node: String, lag: Long?, delay: Duration?) {
        val known = meters ?: return
        known.lag.follow(node, lag?.toDouble())
        known.delay.follow(node, delay?.toDouble(DurationUnit.SECONDS))
    }

    fun forgotten(nodes: List<String>) {
        val known = meters ?: return
        nodes.forEach { node ->
            states.forEach { state -> known.pools.remove(database, node, state) }
            lag(node, lag = null, delay = null)
        }
    }

    private fun Family<Gauge>.follow(node: String, value: Double?) {
        if (value == null) remove(database, node)
        if (value != null) with(database, node).set(value)
    }

    private fun report(event: DatabaseEvent) {
        log.write(event)
        emitter?.emit { event }
    }

    private fun kindOf(isReadOnly: Boolean): String {
        if (isReadOnly) return READ
        return WRITE
    }

    private fun outcomeOf(failure: DatabaseFailure?): String {
        if (failure == null) return COMMITTED
        return when (failure.classification) {
            FailureClass.Uncertain -> UNCERTAIN
            FailureClass.Transient, FailureClass.Permanent -> rejectedOrFailed(failure)
        }
    }

    private fun rejectedOrFailed(failure: DatabaseFailure): String {
        if (failure is DatabaseFailure.Rejected) return REJECTED
        return FAILED
    }

    private companion object {
        private const val STATEMENT_SPAN: String = "kostgres.statement"
        private const val SYSTEM: String = "db.system.name"
        private const val POSTGRESQL: String = "postgresql"
        private const val NAMESPACE: String = "db.namespace"
        private const val OPERATION: String = "db.operation.name"
        private const val SUMMARY: String = "db.query.summary"
        private const val ACCESS: String = "kostgres.access"
        private const val SERVER: String = "server.address"
        private const val FAILURE: String = "kostgres.failure"
        private const val READ: String = "read"
        private const val WRITE: String = "write"
        private const val COMMITTED: String = "committed"
        private const val UNCERTAIN: String = "uncertain"
        private const val FAILED: String = "failed"
        private const val REJECTED: String = "rejected"
        private const val OPENED: String = "opened"
        private const val IN_USE: String = "in_use"
        private const val IDLE: String = "idle"
        private const val OPEN: String = "open"
        private const val WAITING: String = "waiting"
        private val states: List<String> = listOf(IN_USE, IDLE, OPEN, WAITING)
    }
}
