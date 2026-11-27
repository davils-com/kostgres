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

package com.davils.kostgres.core.copy

/**
 * The format of the data a `COPY` reads or writes.
 *
 * @since 1.0.0
 */
public sealed interface CopyFormat {
    /**
     * The clause of the format in a `COPY` statement.
     *
     * @since 1.0.0
     */
    public val clause: String

    /**
     * The text format of PostgreSQL: one line per row, columns separated by tabs.
     *
     * @since 1.0.0
     */
    public object Text : CopyFormat {
        override val clause: String get() = "format text"

        override fun toString(): String = "Text"
    }

    /**
     * Comma separated values.
     *
     * @property hasHeader whether the first line names the columns.
     * @property delimiter what separates the columns.
     * @since 1.0.0
     */
    public class Csv(public val hasHeader: Boolean = false, public val delimiter: CsvDelimiter = CsvDelimiter.Comma) :
        CopyFormat {
        override val clause: String get() = "format csv, header $hasHeader, delimiter ${delimiter.literal}"

        override fun equals(other: Any?): Boolean =
            other is Csv && other.hasHeader == hasHeader && other.delimiter == delimiter

        override fun hashCode(): Int = hasHeader.hashCode() * HASH_FACTOR + delimiter.hashCode()

        override fun toString(): String = "Csv(hasHeader=$hasHeader, delimiter=$delimiter)"

        private companion object {
            private const val HASH_FACTOR: Int = 31
        }
    }

    /**
     * The binary format of PostgreSQL, the fastest and the strictest.
     *
     * @since 1.0.0
     */
    public object Binary : CopyFormat {
        override val clause: String get() = "format binary"

        override fun toString(): String = "Binary"
    }
}
