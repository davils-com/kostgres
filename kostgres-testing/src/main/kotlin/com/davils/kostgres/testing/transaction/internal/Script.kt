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

package com.davils.kostgres.testing.transaction.internal

import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.lock.LockKey
import kotlinx.io.bytestring.ByteString
import java.util.concurrent.ConcurrentLinkedQueue

internal class Script(
    private val rules: List<Rule>,
    private val copies: List<Rule>,
    val held: Set<LockKey>,
    commits: List<DatabaseFailure>,
    private val isStrict: Boolean,
) {
    private val commits = ConcurrentLinkedQueue(commits)

    fun answerOf(sql: String): Answer = answered(candidates = rules, text = sql, what = "statement")

    fun copyOf(table: String): Answer = answered(candidates = copies, text = table, what = "copy of $table")

    fun commitFailure(): DatabaseFailure? = commits.poll()

    private fun answered(candidates: List<Rule>, text: String, what: String): Answer {
        val answer = candidates.firstNotNullOfOrNull { rule -> rule.take(text) }
        check(answer != null || !isStrict) { "No answer is scripted for the $what: $text" }
        return answer ?: EMPTY
    }

    companion object {
        private val WHITE_SPACE: Regex = Regex("\\s+")
        private val EMPTY: Answer = Answer(
            rows = emptyList(),
            affected = 0,
            failure = null,
            data = ByteString(),
            times = Int.MAX_VALUE,
        )

        fun normalized(sql: String): String = sql.trim().replace(WHITE_SPACE, " ")
    }
}
