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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.outbox.internal

import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.delayBefore
import com.davils.kontinuity.core.backoff.exponential
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kontinuity.core.telemetry.SecureEntropy
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.outbox.Delivery
import com.davils.kostgres.outbox.OutboxConfiguration
import com.davils.kostgres.outbox.OutboxMessage
import com.davils.kostgres.outbox.Publisher
import com.davils.kostgres.outbox.RelayState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.uuid.Uuid

internal class RelayLoop(
    private val database: Database,
    private val statements: OutboxStatements,
    private val configuration: OutboxConfiguration,
    private val publisher: Publisher,
    private val state: MutableStateFlow<RelayState>,
    private val meters: OutboxMeters?,
) {
    private val backoff = exponential(initial = configuration.retry, maximum = configuration.maxRetry)
        .jittered(Jitter.Equal)
    private var failures: Int = 0
    private var pause: Duration = Duration.ZERO

    suspend fun run() {
        while (state.value != RelayState.Closed) {
            val rest = when (val claimed = claimed()) {
                is Outcome.Failure -> failed(claimed.failure)
                is Outcome.Success -> relayed(claimed.value)
            }
            rested(rest)
        }
    }

    private suspend fun claimed(): Outcome<List<Claimed>, DatabaseFailure> {
        val lease = Uuid.random()
        val claim = statements.claim(lease = lease, duration = configuration.lease, limit = configuration.batchSize)
        return database.transaction { query(claim) { row -> OutboxStatements.claimedOf(row, lease) }.bind() }
    }

    private fun failed(failure: DatabaseFailure): Duration {
        if (failure == DatabaseFailure.Closed) state.value = RelayState.Closed
        state.compareAndSet(expect = RelayState.Relaying, update = RelayState.Failing)
        failures += 1
        pause = backoff.delayBefore(attempt = failures + 1, previous = pause, entropy = SecureEntropy)
        return pause
    }

    private suspend fun relayed(claimed: List<Claimed>): Duration {
        failures = 0
        pause = Duration.ZERO
        state.compareAndSet(expect = RelayState.Failing, update = RelayState.Relaying)
        claimed.sortedBy(Claimed::position).forEach { message -> settled(message) }
        val isDrained = claimed.size < configuration.batchSize
        return configuration.pollInterval.takeIf { isDrained } ?: Duration.ZERO
    }

    private suspend fun settled(claimed: Claimed) {
        val fetch = statements.payload(claimed)
        val payload = database.transaction { single(fetch) { row -> row[PAYLOAD, SqlType.Bytea] }.bind() }
        val body = payload.getOrNull() ?: return
        val message = OutboxMessage(topic = claimed.topic, key = claimed.key, payload = body)
        val delivery = Delivery(
            id = claimed.id,
            message = message,
            attempt = claimed.attempt,
            createdAt = claimed.createdAt,
        )
        val published = attempted {
            withTimeoutOrNull(configuration.publishTimeout) { publisher.publish(delivery) }
        }
        val error = published.fold(onSuccess = { done -> TIMEOUT.takeIf { done == null } }, onFailure = ::nameOf)
        counted(claimed, error)
        val settlement = settlementOf(claimed, error)
        database.transaction { execute(settlement).bind() }
    }

    private fun settlementOf(claimed: Claimed, error: String?): Statement {
        if (error == null) return statements.published(claimed)
        val isExhausted = claimed.attempt >= configuration.maxAttempts
        val retried = claimed.attempt + 1
        val next = backoff.delayBefore(attempt = retried, previous = Duration.ZERO, entropy = SecureEntropy)
        return statements.buried(claimed, error).takeIf { isExhausted } ?: statements.postponed(claimed, next)
    }

    private fun counted(claimed: Claimed, error: String?) {
        val registered = meters ?: return
        val isExhausted = claimed.attempt >= configuration.maxAttempts
        val name = database.configuration.name
        val family = registered.published.takeIf { error == null } ?: registered.failed
        family.with(name).increment()
        if (error != null && isExhausted) registered.deadLettered.with(name).increment()
    }

    private suspend fun rested(rest: Duration) {
        if (!rest.isPositive()) return
        withTimeoutOrNull(rest) { state.first { current -> current == RelayState.Closed } }
    }

    private companion object {
        private const val PAYLOAD: String = "payload"
        private const val TIMEOUT: String = "timeout"
        private const val UNKNOWN: String = "unknown"

        private fun nameOf(error: Throwable): String = error::class.qualifiedName ?: UNKNOWN
    }
}
