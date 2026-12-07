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

package com.davils.kostgres.kheck.fixture

import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.record.LogEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class RecordingLogger private constructor(
    override val name: LoggerName,
    private val journal: MutableStateFlow<List<LoggedEvent>>,
) : Logger {
    val entries: List<LoggedEvent> get() = journal.value

    val events: List<LogEvent> get() = entries.map { entry -> entry.event }

    val messages: List<String> get() = entries.map { entry -> entry.event.message }

    constructor(name: LoggerName = LoggerName.ROOT) : this(name = name, journal = MutableStateFlow(emptyList()))

    override fun isEnabled(level: LogLevel): Boolean = true

    override fun emit(level: LogLevel, event: LogEvent) {
        journal.update { recorded -> recorded + LoggedEvent(level = level, logger = name, event = event) }
    }

    override fun child(name: String): Logger = RecordingLogger(name = this.name.child(name), journal = journal)

    fun clear() {
        journal.value = emptyList()
    }
}
