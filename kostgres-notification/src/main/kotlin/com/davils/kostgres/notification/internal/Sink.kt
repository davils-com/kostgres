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

package com.davils.kostgres.notification.internal

import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.notification.Notification
import kotlinx.coroutines.channels.Channel
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.minusAssign
import kotlin.concurrent.atomics.plusAssign

internal class Sink(val channels: Set<Identifier>, capacity: Int) {
    private val missed = AtomicLong(0)
    private val subscribed = AtomicBoolean(false)

    val channel: Channel<Notification> = Channel(capacity)

    fun offer(notification: Notification): Boolean {
        flush()
        val isSent = channel.trySend(notification).isSuccess
        if (!isSent) missed += 1L
        return isSent
    }

    fun flush() {
        val gap = missed.load()
        if (gap == 0L) return
        if (channel.trySend(Notification.Lagged(gap)).isSuccess) missed -= gap
    }

    fun attach(): Notification {
        if (subscribed.exchange(true)) return Notification.Reconnected
        return Notification.Subscribed
    }
}
