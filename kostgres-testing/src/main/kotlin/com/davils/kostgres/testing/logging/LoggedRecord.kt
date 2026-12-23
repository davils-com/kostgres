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

package com.davils.kostgres.testing.logging

import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.record.LogEvent
import com.davils.kore.kheck.record.LogValue

/**
 * A record a [RecordingLogger] was given.
 *
 * @property logger the name of the logger that wrote it, such as `kostgres.pool`.
 * @property level the level of the record.
 * @property event the record: its message, fields and cause.
 * @since 2.0.0
 */
public class LoggedRecord(public val logger: LoggerName, public val level: LogLevel, public val event: LogEvent) {
    /**
     * The message of the record.
     *
     * @since 2.0.0
     */
    public val message: String get() = event.message

    /**
     * The fields of the record, by name.
     *
     * @since 2.0.0
     */
    public val fields: Map<String, LogValue> get() = event.fields

    /**
     * Compares the logger, the level and the record.
     *
     * @param other the object to compare with.
     * @return whether [other] is a record of the same logger, level and event.
     * @since 2.0.0
     */
    override fun equals(other: Any?): Boolean =
        other is LoggedRecord && logger == other.logger && level == other.level && event == other.event

    /**
     * Hashes the logger, the level and the record.
     *
     * @return the hash code.
     * @since 2.0.0
     */
    override fun hashCode(): Int = (logger.hashCode() * PRIME + level.hashCode()) * PRIME + event.hashCode()

    /**
     * Shows the logger, the level and the record.
     *
     * @return the record as text.
     * @since 2.0.0
     */
    override fun toString(): String = "LoggedRecord(logger=$logger, level=$level, event=$event)"

    private companion object {
        const val PRIME: Int = 31
    }
}
