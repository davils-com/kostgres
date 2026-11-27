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

package com.davils.kostgres.core.internal.driver

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.SqlState
import com.davils.kostgres.core.failure.TimeoutKind
import kotlin.time.Duration

internal class FailureClassifier(private val isDiagnosticsEnabled: Boolean, private val socketTimeout: Duration) {
    fun classify(failure: DriverFailure, phase: Phase, isCancelled: Boolean = false): DatabaseFailure =
        when (failure) {
            is DriverFailure.Refused -> DatabaseFailure.Unsupported(failure.reason)
            is DriverFailure.Insecure -> DatabaseFailure.Tls(diagnosticOf(failure.reason))
            is DriverFailure.TimedOut -> DatabaseFailure.Timeout(TimeoutKind.Socket, phase, socketTimeout)
            is DriverFailure.Broken -> DatabaseFailure.Connection(phase, diagnosticOf(failure.reason))
            is DriverFailure.Answered -> answered(failure, phase, isCancelled)
        }

    private fun answered(failure: DriverFailure.Answered, phase: Phase, isCancelled: Boolean): DatabaseFailure {
        val state = SqlState.parseOrNull(failure.state) ?: return DatabaseFailure.Connection(phase, null)
        val timeout = timeoutOf(state.condition, isCancelled)
        if (timeout != null) return DatabaseFailure.Timeout(timeout, phase)
        return DatabaseFailure.Server(
            state = state,
            constraint = failure.constraint,
            table = failure.table,
            column = failure.column,
            diagnostic = diagnosticOf(failure.reason),
        )
    }

    private fun timeoutOf(condition: Condition, isCancelled: Boolean): TimeoutKind? {
        if (condition == Condition.QueryCanceled) return TimeoutKind.Statement.takeUnless { isCancelled }
        return TIMEOUTS[condition]
    }

    private fun diagnosticOf(reason: String?): String? {
        if (!isDiagnosticsEnabled || reason == null) return null
        return SafeText.text(reason)
    }

    private companion object {
        private val TIMEOUTS: Map<Condition, TimeoutKind> = mapOf(
            Condition.LockNotAvailable to TimeoutKind.Lock,
            Condition.IdleInTransactionSessionTimeout to TimeoutKind.IdleInTransaction,
            Condition.TransactionTimeout to TimeoutKind.Transaction,
        )
    }
}
