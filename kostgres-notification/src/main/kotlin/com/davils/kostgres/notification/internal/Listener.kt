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

package com.davils.kostgres.notification.internal

import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.delayBefore
import com.davils.kontinuity.core.backoff.exponential
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kontinuity.core.telemetry.SecureEntropy
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.contained
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.notification.Notification
import com.davils.kostgres.notification.NotifierConfiguration
import com.davils.kostgres.notification.NotifierState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.postgresql.PGConnection
import java.sql.Connection
import kotlin.time.Duration

internal class Listener(
    private val database: Database,
    private val configuration: NotifierConfiguration,
    private val registry: Registry,
    private val wakeup: Identifier,
    private val state: MutableStateFlow<NotifierState>,
    private val meters: NotificationMeters?,
) {
    private val backoff = exponential(initial = configuration.retry, maximum = configuration.maxRetry)
        .jittered(Jitter.Equal)

    suspend fun run() {
        var attempt = 1
        var pause = Duration.ZERO
        while (registry.sinks.isNotEmpty()) {
            val isServed = served()
            attempt = nextAttempt(isServed, attempt)
            if (registry.sinks.isEmpty()) break
            state.value = NotifierState.Reconnecting
            meters?.run { reconnects.with(database.configuration.name).increment() }
            pause = backoff.delayBefore(attempt = attempt + 1, previous = pause, entropy = SecureEntropy)
            delay(pause)
        }
        state.compareAndSet(expect = NotifierState.Listening, update = NotifierState.Idle)
        state.compareAndSet(expect = NotifierState.Reconnecting, update = NotifierState.Idle)
        state.compareAndSet(expect = NotifierState.Connecting, update = NotifierState.Idle)
    }

    private fun nextAttempt(isServed: Boolean, attempt: Int): Int {
        if (isServed) return 1
        return attempt + 1
    }

    private suspend fun served(): Boolean = when (val opened = database.sessions.dedicated()) {
        is Outcome.Failure -> false
        is Outcome.Success -> opened.value.use { connection -> listened(connection) }
    }

    private suspend fun listened(connection: Connection): Boolean {
        val listener = connection.unwrap(PGConnection::class.java)
        val listening = mutableSetOf<Identifier>()
        val attached = mutableSetOf<Sink>()
        state.value = NotifierState.Listening
        var isAlive = changed(connection = connection, added = setOf(wakeup), removed = emptySet())
        while (isAlive && registry.sinks.isNotEmpty()) {
            val wanted = registry.channels
            isAlive = changed(connection = connection, added = wanted - listening, removed = listening - wanted)
            listening.clear()
            listening += wanted
            greeted(attached)
            if (isAlive) isAlive = polled(listener)
        }
        return true
    }

    private suspend fun changed(connection: Connection, added: Set<Identifier>, removed: Set<Identifier>): Boolean {
        val listens = added.map { channel -> LISTEN + channel.quoted }
        val commands = listens + removed.map { channel -> UNLISTEN + channel.quoted }
        if (commands.isEmpty()) return true
        val sent = withContext(database.dispatcher) {
            contained { connection.createStatement().use { statement -> commands.forEach(statement::execute) } }
        }
        return sent.isSuccess
    }

    private fun greeted(attached: MutableSet<Sink>) {
        val sinks = registry.sinks
        sinks.filter { sink -> attached.add(sink) }.forEach { sink -> sink.offer(sink.attach()) }
        attached.retainAll(sinks.toSet())
        sinks.forEach(Sink::flush)
    }

    private suspend fun polled(listener: PGConnection): Boolean {
        val milliseconds = configuration.pollInterval.inWholeMilliseconds.toInt()
        val arrived = withContext(database.dispatcher) { contained { listener.getNotifications(milliseconds) } }
        val notifications = arrived.getOrNull() ?: return false
        notifications.forEach { notification ->
            val channel = Identifier.parseOrNull(notification.name) ?: return@forEach
            if (channel == wakeup) return@forEach
            dispatched(Notification.Message(channel, notification.parameter, notification.pid))
        }
        return true
    }

    private fun dispatched(message: Notification.Message) {
        val receivers = registry.sinks.filter { sink -> message.channel in sink.channels }
        receivers.forEach { sink -> counted(sink.offer(message)) }
    }

    private fun counted(isDelivered: Boolean) {
        val name = database.configuration.name
        val family = meters?.run { delivered.takeIf { isDelivered } ?: dropped } ?: return
        family.with(name).increment()
    }

    private companion object {
        private const val LISTEN: String = "listen "
        private const val UNLISTEN: String = "unlisten "
    }
}
