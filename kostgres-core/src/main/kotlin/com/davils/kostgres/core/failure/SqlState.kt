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

package com.davils.kostgres.core.failure

/**
 * The SQLSTATE a server answered with: five characters, digits and upper-case letters.
 *
 * @property value the five characters.
 * @throws IllegalArgumentException if [value] is not five digits or upper-case letters.
 * @since 1.0.0
 */
@JvmInline
public value class SqlState(public val value: String) {
    init {
        require(isState(value)) { "An SQLSTATE is five digits or upper-case letters" }
    }

    /**
     * The class of the state, its first two characters.
     *
     * @since 1.0.0
     */
    public val sqlClass: SqlClass get() = SqlClass.of(value.take(CLASS_LENGTH))

    /**
     * The condition of the state, [Condition.Unknown] when it is not listed.
     *
     * @since 1.0.0
     */
    public val condition: Condition get() = Condition.of(value)

    /**
     * What the state says about trying again: the classification of its condition, or of its class when the
     * condition is not listed.
     *
     * @since 1.0.0
     */
    public val classification: FailureClass
        get() {
            val known = condition
            if (known != Condition.Unknown) return known.classification
            return sqlClass.classification
        }

    override fun toString(): String = value

    /**
     * Reading of SQLSTATE texts.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val LENGTH: Int = 5
        private const val CLASS_LENGTH: Int = 2

        /**
         * Reads [text] as an SQLSTATE.
         *
         * @param text the text to read.
         * @return the state, or `null` if [text] is not five digits or upper-case letters.
         * @since 1.0.0
         */
        public fun parseOrNull(text: String): SqlState? {
            if (!isState(text)) return null
            return SqlState(text)
        }

        private fun isState(text: String): Boolean = text.length == LENGTH && text.all(::isStateCharacter)

        private fun isStateCharacter(character: Char): Boolean = character in '0'..'9' || character in 'A'..'Z'
    }
}
