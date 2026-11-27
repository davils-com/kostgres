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

package com.davils.kostgres.core.name

import com.davils.kostgres.core.Limits

private const val QUOTE: Char = '"'

/**
 * The name of a table, a column, a schema, a channel or another object, safe to put into SQL.
 *
 * An identifier is one to [Limits.MAX_IDENTIFIER_LENGTH] characters: lower-case ASCII letters, digits and
 * underscores, starting with a letter or an underscore. This is stricter than PostgreSQL, so an identifier never needs
 * escaping, never folds to another name and never meets a keyword unquoted: [quoted] is the only form Kostgres writes
 * into SQL. Every name that is put into SQL dynamically must be an identifier, never a string that was put together.
 *
 * @property value the name.
 * @throws IllegalArgumentException if [value] is not a valid identifier; the message never repeats it.
 * @since 1.0.0
 */
@JvmInline
public value class Identifier(public val value: String) {
    init {
        require(isIdentifier(value)) {
            "An identifier is 1 to ${Limits.MAX_IDENTIFIER_LENGTH} lower-case letters, digits and underscores, " +
                "starting with a letter or an underscore"
        }
    }

    /**
     * The identifier in double quotes, the only form Kostgres writes into SQL.
     *
     * @since 1.0.0
     */
    public val quoted: String get() = "$QUOTE$value$QUOTE"

    override fun toString(): String = value

    /**
     * Reading of identifiers.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Reads [text] as an identifier.
         *
         * @param text the text to read.
         * @return the identifier, or `null` if [text] is not a valid identifier.
         * @since 1.0.0
         */
        public fun parseOrNull(text: String): Identifier? {
            if (!isIdentifier(text)) return null
            return Identifier(text)
        }

        internal fun isIdentifier(text: String): Boolean {
            if (text.isEmpty() || text.length > Limits.MAX_IDENTIFIER_LENGTH) return false
            return isStart(text[0]) && text.all(::isPart)
        }

        private fun isStart(character: Char): Boolean = character in 'a'..'z' || character == '_'

        private fun isPart(character: Char): Boolean = isStart(character) || character in '0'..'9'
    }
}
