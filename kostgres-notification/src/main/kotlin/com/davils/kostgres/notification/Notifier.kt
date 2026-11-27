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

package com.davils.kostgres.notification

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.notification.internal.Listener
import com.davils.kostgres.notification.internal.NotificationMeters
import com.davils.kostgres.notification.internal.Registry
import com.davils.kostgres.notification.internal.Sink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import java.security.SecureRandom
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Sends notifications with `NOTIFY` and delivers those of the channels its subscriptions listen to, built by
 * [notifier].
 *
 * The listener holds a connection of its own through the sealed driver path of the database while anybody listens,
 * opens it again after a backoff when it is lost and releases it once the last subscription ends. It runs in the
 * scope the notifier was built with. Every subscription buffers its notifications; one that does not keep up drops
 * the oldest it could not take and learns how many through [Notification.Lagged]. A new subscription takes effect at
 * once: the notifier wakes the listener through a channel of its own.
 *
 * @property configuration the description of the notifier.
 * @since 1.0.0
 */
public class Notifier internal constructor(
    private val database: Database,
    private val scope: CoroutineScope,
    public val configuration: NotifierConfiguration,
) : AutoCloseable {
    private val mutableState = MutableStateFlow(NotifierState.Idle)
    private val registry = Registry()
    private val loop = AtomicReference<Job?>(null)
    private val wakeup: Identifier = Identifier(WAKEUP_PREFIX + tokenOf())
    private val meters: NotificationMeters? = metersOf(database)

    /**
     * Where the listener stands.
     *
     * @since 1.0.0
     */
    public val state: StateFlow<NotifierState> = mutableState.asStateFlow()

    /**
     * Sends [payload] to the listeners of [channel] in a transaction of its own, or inside the transaction this call
     * runs in, so the notification goes out only if that transaction commits.
     *
     * @param channel the channel.
     * @param payload the payload, fewer than 8000 bytes in UTF-8; empty by default.
     * @return nothing; `Unsupported` with [UnsupportedReason.PayloadTooLarge] for a payload that is too large; or why
     *   the transaction failed.
     * @since 1.0.0
     */
    public suspend fun notify(channel: Identifier, payload: String = ""): Outcome<Unit, DatabaseFailure> {
        val sent = database.transaction { notify(channel, payload).bind() }
        return sent
    }

    /**
     * Subscribes to [channels]. The flow first emits [Notification.Subscribed], then every notification of the
     * channels, [Notification.Lagged] after it dropped some and [Notification.Reconnected] after the connection of the
     * listener was lost. Collecting it starts the listener; ending the collection ends the subscription.
     *
     * @param channels the channels, at least one.
     * @return the notifications; `Unsupported` behind a pooler in transaction mode, which keeps no session to listen
     *   on; `Closed` after [close].
     * @throws IllegalArgumentException if [channels] is empty.
     * @since 1.0.0
     */
    public fun listen(channels: Set<Identifier>): Outcome<Flow<Notification>, DatabaseFailure> {
        require(channels.isNotEmpty()) { "A subscription listens to at least one channel" }
        val refusal = refusalOf()
        if (refusal != null) return Outcome.Failure(refusal)
        return Outcome.Success(subscribed(channels))
    }

    /**
     * Closes the notifier: the listener releases its connection and every subscription ends. Closing it again does
     * nothing.
     *
     * @since 1.0.0
     */
    override fun close() {
        val previous = mutableState.getAndUpdate { NotifierState.Closed }
        if (previous == NotifierState.Closed) return
        loop.exchange(null)?.cancel()
        registry.clear().forEach { sink -> sink.channel.close() }
    }

    override fun toString(): String = "Notifier(${mutableState.value}, ${registry.sinks.size} subscriptions)"

    private fun subscribed(channels: Set<Identifier>): Flow<Notification> = flow {
        val sink = Sink(channels, configuration.bufferCapacity)
        registry.register(sink)
        try {
            if (started()) emitAll(sink.channel)
        } finally {
            registry.unregister(sink)
            sink.channel.close()
        }
    }

    private suspend fun started(): Boolean {
        if (mutableState.value == NotifierState.Closed) return false
        val isRunning = loop.load()?.isActive == true
        if (isRunning) woken()
        if (!isRunning) launched()
        return true
    }

    private fun launched() {
        mutableState.value = NotifierState.Connecting
        val listener = Listener(
            database = database,
            configuration = configuration,
            registry = registry,
            wakeup = wakeup,
            state = mutableState,
            meters = meters,
        )
        loop.store(scope.launch { listener.run() })
    }

    private suspend fun woken() {
        database.transaction { notify(wakeup, "").bind() }
    }

    private fun refusalOf(): DatabaseFailure? {
        if (mutableState.value == NotifierState.Closed) return DatabaseFailure.Closed
        val isPooled = database.configuration.profile == Profile.TransactionPooler
        return DatabaseFailure.Unsupported(UnsupportedReason.TransactionPooler).takeIf { isPooled }
    }

    private companion object {
        private const val WAKEUP_PREFIX: String = "kostgres_wakeup_"
        private const val TOKEN_BYTES: Int = 8
        private val random: SecureRandom = SecureRandom()

        private fun tokenOf(): String {
            val bytes = ByteArray(TOKEN_BYTES)
            random.nextBytes(bytes)
            return bytes.toHexString()
        }

        private fun metersOf(database: Database): NotificationMeters? {
            val registry = database.configuration.telemetry.meters ?: return null
            return NotificationMeters(registry)
        }
    }
}
