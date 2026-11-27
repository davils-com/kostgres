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

package com.davils.kostgres.core.replica

private const val RADIX: Int = 16
private const val SEPARATOR: Char = '/'
private const val OFFSET_MASK: Long = 0xFFFF_FFFFL
private const val MAX_PART_LENGTH: Int = 8

/**
 * A position in the write-ahead log of PostgreSQL, a log sequence number such as `16/B374D848`.
 *
 * A transaction that tracks its position returns where the primary stood after its commit, and a later read that
 * waits for that position on a replica sees what the transaction wrote.
 *
 * @property value the position as an unsigned number in a signed long.
 * @since 1.0.0
 */
@JvmInline
public value class Position(public val value: Long) : Comparable<Position> {
    override fun compareTo(other: Position): Int = value.toULong().compareTo(other.value.toULong())

    override fun toString(): String {
        val segment = (value ushr Int.SIZE_BITS).toString(RADIX)
        val offset = (value and OFFSET_MASK).toString(RADIX)
        return "${segment.uppercase()}$SEPARATOR${offset.uppercase()}"
    }

    /**
     * Reading of positions.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The position of a commit whose position the primary could not tell, the highest position there is. No
         * replica has replayed it, so a read after it goes to the primary, or fails with
         * [com.davils.kostgres.core.failure.DatabaseFailure.NoReplica] when it must read from a replica.
         *
         * @since 1.0.0
         */
        public val UNKNOWN: Position = Position(-1L)

        /**
         * Reads [text] as a position: two parts of one to eight hexadecimal digits, separated by a slash.
         *
         * @param text the text to read.
         * @return the position, or `null` if [text] is not one.
         * @since 1.0.0
         */
        public fun parseOrNull(text: String): Position? {
            val parts = text.split(SEPARATOR)
            if (parts.size != 2 || !parts.all(::isPart)) return null
            val segment = parts[0].toLong(RADIX) shl Int.SIZE_BITS
            return Position(segment or parts[1].toLong(RADIX))
        }

        private fun isPart(part: String): Boolean =
            part.length in 1..MAX_PART_LENGTH && part.all { character -> character.digitToIntOrNull(RADIX) != null }
    }
}
