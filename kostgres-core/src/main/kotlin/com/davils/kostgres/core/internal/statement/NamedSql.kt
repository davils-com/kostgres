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

internal class NamedSql private constructor(val text: String, val names: List<String>) {
    companion object {
        private const val UNTERMINATED: String = "A statement ends inside a literal, a quoted name or a comment"
        private const val TOO_MANY: String = "A statement has more than ${Limits.MAX_PARAMETERS} parameters"
        private const val TOO_LONG: String = "A statement is longer than ${Limits.MAX_STATEMENT_LENGTH} characters"

        fun parse(source: String): NamedSql {
            require(source.length <= Limits.MAX_STATEMENT_LENGTH) { TOO_LONG }
            val lexer = Lexer(source)
            lexer.run()
            require(lexer.names.size <= Limits.MAX_PARAMETERS) { TOO_MANY }
            return NamedSql(text = lexer.output.toString(), names = lexer.names.immutableList())
        }

        private class Lexer(private val source: String) {
            val output: StringBuilder = StringBuilder(source.length)
            val names: MutableList<String> = mutableListOf()
            private var index: Int = 0

            fun run() {
                while (index < source.length) step()
            }

            private fun step() {
                val current = source[index]
                val next = source.getOrNull(index + 1)
                when {
                    current == '\'' -> quoted('\'', isEscaping = isEscapeString())
                    current == '"' -> quoted('"', isEscaping = false)
                    current == '-' && next == '-' -> lineComment()
                    current == '/' && next == '*' -> blockComment()
                    current == '$' -> dollar()
                    current == ':' -> colon(next)
                    current == '?' -> marker()
                    else -> copy(1)
                }
            }

            private fun isEscapeString(): Boolean {
                val before = source.getOrNull(index - 1) ?: return false
                val isPrefix = before == 'e' || before == 'E'
                val isWordStart = index < 2 || !isNamePart(source[index - 2])
                return isPrefix && isWordStart
            }

            private fun quoted(quote: Char, isEscaping: Boolean) {
                var position = index + 1
                while (position < source.length) {
                    val character = source[position]
                    val isEscape = isEscaping && character == '\\'
                    if (isEscape) {
                        position += 2
                        continue
                    }
                    if (character == quote && source.getOrNull(position + 1) == quote) {
                        position += 2
                        continue
                    }
                    if (character == quote) return copyTo(position + 1)
                    position++
                }
                throw IllegalArgumentException(UNTERMINATED)
            }

            private fun lineComment() {
                val end = source.indexOf('\n', index)
                if (end < 0) return copyTo(source.length)
                copyTo(end + 1)
            }

            private fun blockComment() {
                var depth = 0
                var position = index
                while (position < source.length - 1) {
                    val pair = source.substring(position, position + 2)
                    val delta = depthChange(pair)
                    depth += delta
                    if (delta != 0) position++
                    if (depth == 0) return copyTo(position + 1)
                    position++
                }
                throw IllegalArgumentException(UNTERMINATED)
            }

            private fun depthChange(pair: String): Int {
                if (pair == "/*") return 1
                if (pair == "*/") return -1
                return 0
            }

            private fun dollar() {
                val close = source.indexOf('$', index + 1)
                val tag = close.takeIf { found -> found > 0 }?.let { found -> source.substring(index, found + 1) }
                if (tag == null || !isDollarTag(tag)) return copy(1)
                val end = source.indexOf(tag, close + 1)
                require(end >= 0) { UNTERMINATED }
                copyTo(end + tag.length)
            }

            private fun isDollarTag(tag: String): Boolean {
                val inner = tag.substring(1, tag.length - 1)
                if (inner.isEmpty()) return true
                return isNameStart(inner.first()) && inner.all(::isNamePart)
            }

            private fun colon(next: Char?) {
                if (next == ':' || next == '=') return copy(2)
                val isParameter = next != null && isNameStart(next)
                if (!isParameter) return copy(1)
                var end = index + 2
                while (end < source.length && isNamePart(source[end])) end++
                names += source.substring(index + 1, end)
                output.append('?')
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
        }
    }
}
