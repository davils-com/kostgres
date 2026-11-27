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

package com.davils.kostgres.core.transaction

import com.davils.kostgres.core.replica.Position

/**
 * The result of a committed transaction and where the primary stood after the commit.
 *
 * @param T the type of the result.
 * @property value the result of the block of the transaction.
 * @property position the position of the primary after the commit, or `null` for a transaction that only read or did
 *   not track its position; a read that waits for it on a replica sees what the transaction wrote. When the primary
 *   could not tell its position after the commit, it is [Position.UNKNOWN], which sends such a read to the primary.
 * @since 1.0.0
 */
public class Commit<out T>(public val value: T, public val position: Position?) {
    override fun equals(other: Any?): Boolean = other is Commit<*> && other.value == value && other.position == position

    override fun hashCode(): Int = value.hashCode() * HASH_FACTOR + position.hashCode()

    override fun toString(): String = "Commit(position=${position ?: NO_POSITION})"

    private companion object {
        private const val HASH_FACTOR: Int = 31
        private const val NO_POSITION: String = "none"
    }
}
