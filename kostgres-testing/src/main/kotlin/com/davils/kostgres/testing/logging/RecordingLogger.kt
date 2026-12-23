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

package com.davils.kostgres.testing.logging

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.record.LogEvent

/**
 * A logger that keeps every record it is given, for tests that check what a database logs, such as
 * `postgres(scope, dispatcher) { logger = recording }`.
 *
 * Every level is enabled. A child shares the records of its parent and carries its own name, so
 * `recording.records` holds the records of every logger below it, in the order they were written. The logger is
 * thread-safe and never blocks for longer than it takes to append a record.
 *
 * @since 2.0.0
 */
public class RecordingLogger private constructor(override val name: LoggerName, private val journal: Journal) : Logger {
    /**
     * The records written so far, oldest first; a copy that does not change afterwards.
     *
     * @since 2.0.0
     */
    public val records: List<LoggedRecord> get() = journal.records()

    /**
     * Creates a logger at the root, whose records start empty.
     *
     * @since 2.0.0
     */
    public constructor() : this(LoggerName.ROOT, Journal())

    /**
     * Every level is enabled.
     *
     * @param level the level.
     * @return `true`.
     * @since 2.0.0
     */
    override fun isEnabled(level: LogLevel): Boolean = true

    /**
     * Keeps the record.
     *
     * @param level the level of the record.
     * @param event the record.
     * @since 2.0.0
     */
    override fun emit(level: LogLevel, event: LogEvent) {
        journal.add(LoggedRecord(logger = name, level = level, event = event))
    }

    /**
     * Returns the child [name] of this logger, which shares its records.
     *
     * @param name the segment of the child.
     * @return the child.
     * @since 2.0.0
     */
    override fun child(name: String): Logger = RecordingLogger(this.name.child(name), journal)

    /**
     * Shows the name and the number of records.
     *
     * @return the logger as text.
     * @since 2.0.0
     */
    override fun toString(): String = "RecordingLogger(name=$name, records=${records.size})"

    private class Journal {
        private val guard: Guard = guard()
        private val kept: MutableList<LoggedRecord> = mutableListOf()

        fun add(record: LoggedRecord) {
            guard.locked { kept += record }
        }

        fun records(): List<LoggedRecord> = guard.locked { kept.immutableList() }
    }
}
