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

package com.davils.kostgres.core.fixture

import java.util.concurrent.atomic.AtomicBoolean

internal class LockServer {
    val isFree: AtomicBoolean = AtomicBoolean(true)
    val isBroken: AtomicBoolean = AtomicBoolean(false)
    val isRefusing: AtomicBoolean = AtomicBoolean(false)

    fun answer(sql: String): FakeAnswer {
        val isLocking = sql.startsWith(TRY)
        val isPing = sql == PING
        val failure = sqlFailure(ENDED).takeIf { isPing && isBroken.get() }
            ?: sqlFailure(DENIED).takeIf { isLocking && isRefusing.get() }
        val isAnswered = !isLocking || isFree.get()
        return FakeAnswer(rows = listOf(mapOf(RESULT to isAnswered)), failure = failure)
    }

    private companion object {
        private const val TRY: String = "select pg_try_advisory"
        private const val PING: String = "select 1"
        private const val ENDED: String = "57P01"
        private const val DENIED: String = "42501"
        private const val RESULT: String = "answer"
    }
}
