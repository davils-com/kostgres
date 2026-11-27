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

package com.davils.kostgres.core.internal.statement

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kostgres.core.Limits

internal class NamedSql private constructor(private val segments: List<String>, val names: List<String>) {
    val text: String get() = compiled(emptyMap())

    fun compiled(identifiers: Map<String, String>): String {
        val text = StringBuilder(segments.first())
        names.forEachIndexed { position, name ->
            val following = segments[position + 1]
            text.append(identifiers[name] ?: placeholderBefore(following))
            text.append(following)
        }
        return text.toString()
    }

    private fun placeholderBefore(following: String): String =
        SEPARATED.takeIf { following.startsWith(PLACEHOLDER) } ?: PLACEHOLDER

    companion object {
        private const val PLACEHOLDER: String = "?"
        private const val SEPARATED: String = "? "
        private const val POSITIONAL: String = "A statement names its parameters as :name, never by position as \$1"
        private const val FIRST_FOREIGN: Int = 0x80
        private const val UNTERMINATED: String = "A statement ends inside a literal, a quoted name or a comment"
        private const val TOO_MANY: String = "A statement has more than ${Limits.MAX_PARAMETERS} parameters"
        private val DEPTHS: Map<String, Int> = mapOf("/*" to 1, "*/" to -1)
        private val LINE_ENDS: CharArray = charArrayOf('\n', '\r')
        private const val TOO_LONG: String = "A statement is longer than ${Limits.MAX_STATEMENT_LENGTH} characters"

        fun parse(source: String): NamedSql {
            require(source.length <= Limits.MAX_STATEMENT_LENGTH) { TOO_LONG }
            val lexer = Lexer(source)
            lexer.run()
            require(lexer.names.size <= Limits.MAX_PARAMETERS) { TOO_MANY }
            lexer.cut()
            return NamedSql(segments = lexer.segments.immutableList(), names = lexer.names.immutableList())
        }

        private class Lexer(private val source: String) {
            val output: StringBuilder = StringBuilder(source.length)
            val names: MutableList<String> = mutableListOf()
            val segments: MutableList<String> = mutableListOf()
            private var index: Int = 0

            fun run() {
                while (index < source.length) step()
            }

            fun cut() {
                segments += output.toString()
                output.clear()
            }

            private fun step() {
                val current = source[index]
                val next = source.getOrNull(index + 1)
                val start = index
                when {
                    current == '\'' -> quoted('\'', isEscaping = isEscapeString())
                    current == '"' -> quoted('"', isEscaping = false)
                    current == '-' && next == '-' -> lineComment()
                    current == '/' && next == '*' -> blockComment()
                    current == '$' -> dollar()
                    current == ':' -> colon(next)
                    current == '?' -> marker()
                }
                if (index == start) copy(1)
            }

            private fun isEscapeString(): Boolean {
                val before = source.getOrNull(index - 1) ?: return false
                val isPrefix = before == 'e' || before == 'E'
                return isPrefix && !isAfterWord(index - 1)
            }

            private fun isAfterWord(position: Int): Boolean = source.getOrNull(position - 1)?.let(::isWordPart) == true

            private fun quoted(quote: Char, isEscaping: Boolean) {
                var position = index + 1
                while (position < source.length) {
                    val character = source[position]
                    val isEscape = isEscaping && character == '\\'
                    val isDoubled = character == quote && source.getOrNull(position + 1) == quote
                    if (character == quote && !isDoubled) return copyTo(position + 1)
                    position += widthOf(isEscape || isDoubled)
                }
                throw IllegalArgumentException(UNTERMINATED)
            }

            private fun widthOf(isPair: Boolean): Int {
                if (isPair) return 2
                return 1
            }

            private fun lineComment() {
                val end = source.indexOfAny(chars = LINE_ENDS, startIndex = index)
                if (end < 0) return copyTo(source.length)
                copyTo(end + 1)
            }

            private fun blockComment() {
                var depth = 0
                var position = index
                while (position < source.length - 1) {
                    val pair = source.substring(startIndex = position, endIndex = position + 2)
                    val delta = depthChange(pair)
                    depth += delta
                    if (delta != 0) position++
                    if (depth == 0) return copyTo(position + 1)
                    position++
                }
                throw IllegalArgumentException(UNTERMINATED)
            }

            private fun depthChange(pair: String): Int = DEPTHS[pair] ?: 0

            private fun dollar() {
                val isQuoteStart = !isAfterWord(index)
                require(!isQuoteStart || source.getOrNull(index + 1) !in '0'..'9') { POSITIONAL }
                val close = source.indexOf('$', index + 1)
                val tag = tagUpTo(close)
                if (!isQuoteStart || tag == null || !isDollarTag(tag)) return copy(1)
                val end = source.indexOf(tag, close + 1)
                require(end >= 0) { UNTERMINATED }
                copyTo(end + tag.length)
            }

            private fun tagUpTo(close: Int): String? {
                if (close <= 0) return null
                return source.substring(startIndex = index, endIndex = close + 1)
            }

            private fun isDollarTag(tag: String): Boolean {
                val inner = tag.substring(startIndex = 1, endIndex = tag.length - 1)
                if (inner.isEmpty()) return true
                return isTagStart(inner.first()) && inner.all(::isTagPart)
            }

            private fun colon(next: Char?) {
                if (next == ':' || next == '=') return copy(2)
                val isParameter = next != null && isNameStart(next)
                if (!isParameter) return copy(1)
                var end = index + 2
                while (end < source.length && isNamePart(source[end])) end++
                names += source.substring(startIndex = index + 1, endIndex = end)
                cut()
                index = end
            }

            private fun marker() {
                output.append("??")
                index++
            }

            private fun copy(count: Int) = copyTo(index + count)

            private fun copyTo(end: Int) {
                output.append(source, index, end)
                index = end
            }

            private fun isNameStart(character: Char): Boolean =
                character in 'a'..'z' || character in 'A'..'Z' || character == '_'

            private fun isNamePart(character: Char): Boolean = isNameStart(character) || character in '0'..'9'

            private fun isTagStart(character: Char): Boolean = isNameStart(character) || character.code >= FIRST_FOREIGN

            private fun isTagPart(character: Char): Boolean = isTagStart(character) || character in '0'..'9'

            private fun isWordPart(character: Char): Boolean = isTagPart(character) || character == '$'
        }
    }
}
