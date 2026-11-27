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

package com.davils.kostgres.notification.internal

import com.davils.kostgres.core.name.Identifier

internal class Registry {
    private val lock = Any()

    @Volatile
    private var registered: List<Sink> = emptyList()

    val sinks: List<Sink> get() = registered

    val channels: Set<Identifier> get() = sinks.flatMapTo(mutableSetOf()) { sink -> sink.channels }

    fun register(sink: Sink) {
        synchronized(lock) { registered = registered + sink }
    }

    fun unregister(sink: Sink) {
        synchronized(lock) { registered = registered - sink }
    }

    fun clear(): List<Sink> = synchronized(lock) {
        val cleared = registered
        registered = emptyList()
        cleared
    }
}
