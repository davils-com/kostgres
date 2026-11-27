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

package com.davils.kostgres.core.internal.transaction

import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.transaction.TransactionOptions
import kotlin.time.Duration

internal object TransactionSettings {
    const val STATEMENT_TIMEOUT: String = "statement_timeout"
    const val LOCK_TIMEOUT: String = "lock_timeout"
    const val IDLE_TIMEOUT: String = "idle_in_transaction_session_timeout"
    const val TRANSACTION_TIMEOUT: String = "transaction_timeout"
    const val APPLICATION_NAME: String = "application_name"
    private const val LONGEST: Long = Int.MAX_VALUE.toLong()

    fun of(limit: Duration): String {
        val milliseconds = limit.inWholeMilliseconds.coerceIn(minimumValue = 1, maximumValue = LONGEST)
        return milliseconds.toString()
    }

    fun limits(options: TransactionOptions, applicationName: String): Limited {
        val remaining = options.deadline?.remaining ?: Duration.INFINITE
        val statement = minOf(a = options.statementTimeout, b = remaining)
        val total = minOf(a = options.timeout, b = remaining)
        val lock = minOf(a = options.lockTimeout, b = statement)
        val settings = buildMap {
            put(key = STATEMENT_TIMEOUT, value = of(statement))
            put(key = LOCK_TIMEOUT, value = of(lock))
            put(key = IDLE_TIMEOUT, value = of(options.idleTimeout))
            put(key = TRANSACTION_TIMEOUT, value = of(total))
            labelOf(applicationName, options.operation)?.let { label -> put(key = APPLICATION_NAME, value = label) }
        }
        return Limited(settings = settings, statementTimeout = statement, lockTimeout = lock)
    }

    private fun labelOf(applicationName: String, operation: String): String? {
        val label = "$applicationName $operation"
        return label.takeIf { found -> found.length <= Limits.MAX_APPLICATION_NAME_LENGTH }
    }

    data class Limited(val settings: Map<String, String>, val statementTimeout: Duration, val lockTimeout: Duration)
}
