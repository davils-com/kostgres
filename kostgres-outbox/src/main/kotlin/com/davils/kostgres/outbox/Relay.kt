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

package com.davils.kostgres.outbox

import com.davils.kostgres.core.Database
import com.davils.kostgres.outbox.internal.OutboxMeters
import com.davils.kostgres.outbox.internal.OutboxStatements
import com.davils.kostgres.outbox.internal.RelayLoop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * Publishes the messages of an [Outbox], built by [Outbox.relay].
 *
 * The relay claims a batch of due messages with `FOR UPDATE SKIP LOCKED`, leases them for the lease of the outbox
 * and hands them to its publisher in order. A published message is deleted; a failed one waits for a growing,
 * jittered pause and becomes a [DeadLetter] after the most attempts. A relay that dies leaves its leases behind,
 * and another relay claims those messages once the leases ran out, so a message is published at least once.
 *
 * @since 1.0.0
 */
public class Relay internal constructor(
    database: Database,
    statements: OutboxStatements,
    configuration: OutboxConfiguration,
    publisher: Publisher,
    scope: CoroutineScope,
    meters: OutboxMeters?,
) : AutoCloseable {
    private val mutableState = MutableStateFlow(RelayState.Relaying)
    private val job: Job

    /**
     * Where the relay stands.
     *
     * @since 1.0.0
     */
    public val state: StateFlow<RelayState> = mutableState.asStateFlow()

    init {
        val loop = RelayLoop(
            database = database,
            statements = statements,
            configuration = configuration,
            publisher = publisher,
            state = mutableState,
            meters = meters,
        )
        job = scope.launch { loop.run() }
        job.invokeOnCompletion { mutableState.value = RelayState.Closed }
    }

    /**
     * Stops the relay gracefully: it claims nothing more, settles what it already claimed and ends. When that takes
     * longer than [timeout], the relay is cancelled; the messages it did not settle are claimed again once their
     * leases ran out.
     *
     * @param timeout how long the relay may take to settle its batch.
     * @return whether the relay ended within [timeout].
     * @since 1.0.0
     */
    public suspend fun stop(timeout: Duration): Boolean {
        mutableState.value = RelayState.Closed
        val isEnded = withTimeoutOrNull(timeout) { job.join() } != null
        if (!isEnded) job.cancelAndJoin()
        return isEnded
    }

    /**
     * Cancels the relay at once. The messages it claimed but did not settle are claimed again once their leases ran
     * out. Closing it again does nothing.
     *
     * @since 1.0.0
     */
    override fun close() {
        mutableState.value = RelayState.Closed
        job.cancel()
    }

    override fun toString(): String = "Relay(${mutableState.value})"
}
