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

package com.davils.kostgres.core.lock

import java.security.MessageDigest

/**
 * The key of an advisory lock of PostgreSQL, one 64-bit number shared by every process that locks the same thing.
 *
 * @property value the key.
 * @since 1.0.0
 */
@JvmInline
public value class LockKey(public val value: Long) {
    override fun toString(): String = value.toString()

    /**
     * Derivation of keys.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val ALGORITHM: String = "SHA-256"
        private const val BYTE_MASK: Long = 0xFF
        private const val INT_MASK: Long = 0xFFFF_FFFF

        /**
         * The key of [name]: the first eight bytes of its SHA-256 digest, so every process derives the same key.
         *
         * @param name the name of what is locked, such as `billing.invoice-run`.
         * @return the key.
         * @since 1.0.0
         */
        public fun of(name: String): LockKey {
            val digest = MessageDigest.getInstance(ALGORITHM).digest(name.encodeToByteArray())
            val leading = digest.take(Long.SIZE_BYTES)
            return LockKey(leading.fold(0L) { key, byte -> (key shl Byte.SIZE_BITS) or (byte.toLong() and BYTE_MASK) })
        }

        /**
         * The key of [id] within [namespace], such as the id of a row within the id of its table.
         *
         * @param namespace the upper half of the key.
         * @param id the lower half of the key.
         * @return the key.
         * @since 1.0.0
         */
        public fun of(namespace: Int, id: Int): LockKey {
            val upper = namespace.toLong() shl Int.SIZE_BITS
            return LockKey(upper or (id.toLong() and INT_MASK))
        }
    }
}
