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

package com.davils.kostgres.testing.transaction

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.testing.transaction.internal.Answer
import com.davils.kostgres.testing.transaction.internal.Rule
import com.davils.kostgres.testing.transaction.internal.Script

/**
 * Describes what the statements of [ScriptedTransactions] answer. The first rule that matches a statement and has
 * answers left gives the answer.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ScriptBuilder internal constructor() {
    private val rules: MutableList<Rule> = mutableListOf()
    private val copies: MutableList<Pair<QualifiedName, AnswerBuilder.() -> Unit>> = mutableListOf()
    private val held: MutableSet<LockKey> = mutableSetOf()
    private val commits: MutableList<DatabaseFailure> = mutableListOf()

    /**
     * Whether a statement no rule matches fails the test with an [IllegalStateException]; on by default. Off, it
     * answers with no rows and no affected rows.
     *
     * @since 1.0.0
     */
    public var isStrict: Boolean = true

    /**
     * Answers the statements whose text is [sql], compared with runs of white space as one space.
     *
     * @param sql the text of the statement as it is written, with its named parameters.
     * @param answer describes the answer.
     * @since 1.0.0
     */
    public fun on(sql: String, answer: AnswerBuilder.() -> Unit) {
        val expected = Script.normalized(sql)
        rules += Rule(matches = { text -> Script.normalized(text) == expected }, answer = built(answer))
    }

    /**
     * Answers the statements whose text [pattern] finds.
     *
     * @param pattern what the text of the statement contains.
     * @param answer describes the answer.
     * @since 1.0.0
     */
    public fun on(pattern: Regex, answer: AnswerBuilder.() -> Unit) {
        rules += Rule(matches = { text -> pattern.containsMatchIn(text) }, answer = built(answer))
    }

    /**
     * Answers the `COPY` statements of [table].
     *
     * @param table the table.
     * @param answer describes the answer, such as how many rows it copied and the bytes of a copy out.
     * @since 1.0.0
     */
    public fun onCopy(table: QualifiedName, answer: AnswerBuilder.() -> Unit) {
        copies += table to answer
    }

    /**
     * Lets another session hold the advisory lock of [key], so `tryLock` answers `false` and `lock` times out.
     *
     * @param key the key.
     * @since 1.0.0
     */
    public fun held(key: LockKey) {
        held += key
    }

    /**
     * Fails the commits of the next [times] transactions that reach their commit with [failure].
     *
     * @param failure the failure.
     * @param times how many commits fail, at least one.
     * @throws IllegalArgumentException if [times] is not positive.
     * @since 1.0.0
     */
    public fun failCommit(failure: DatabaseFailure, times: Int = 1) {
        require(times > 0) { "A commit fails at least once" }
        repeat(times) { commits += failure }
    }

    internal fun build(): Script {
        val copied = copies.map { (table, answer) ->
            Rule(matches = { text -> text == table.quoted }, answer = built(answer))
        }
        return Script(
            rules = rules.toList(),
            copies = copied,
            held = held.toSet(),
            commits = commits.toList(),
            isStrict = isStrict,
        )
    }

    private companion object {
        private fun built(answer: AnswerBuilder.() -> Unit): Answer {
            val builder = AnswerBuilder()
            builder.answer()
            return builder.build()
        }
    }
}
