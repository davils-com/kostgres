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
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update

internal class Registry {
    private val registered = AtomicReference<List<Sink>>(emptyList())

    val sinks: List<Sink> get() = registered.load()

    val channels: Set<Identifier> get() = sinks.flatMapTo(mutableSetOf()) { sink -> sink.channels }

    fun register(sink: Sink) {
        registered.update { sinks -> sinks + sink }
    }

    fun unregister(sink: Sink) {
        registered.update { sinks -> sinks - sink }
    }

    fun clear(): List<Sink> = registered.exchange(emptyList())
}
