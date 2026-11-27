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

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.driver.blocking
import com.davils.kostgres.core.internal.session.SessionApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class SessionCalls(
    private val session: SessionApi,
    private val state: TransactionState,
    private val dispatcher: CoroutineDispatcher,
    private val escalation: CancelEscalation,
    private val classifier: FailureClassifier,
) {
    private val serial = Mutex()

    suspend fun <T> call(phase: Phase, action: (SessionApi) -> DriverOutcome<T>): Outcome<T, DatabaseFailure> {
        val outcome = serial.withLock {
            blocking(dispatcher = dispatcher, onCancel = ::interrupted) { action(session) }
        }
        return classified(outcome, phase)
    }

    suspend fun <T> settle(phase: Phase, action: (SessionApi) -> DriverOutcome<T>): Outcome<T, DatabaseFailure> {
        val outcome = withContext(NonCancellable + dispatcher) { serial.withLock { action(session) } }
        return classified(outcome, phase)
    }

    private fun <T> classified(outcome: DriverOutcome<T>, phase: Phase): Outcome<T, DatabaseFailure> =
        when (outcome) {
            is DriverOutcome.Done -> Outcome.Success(outcome.value)
            is DriverOutcome.Failed -> Outcome.Failure(classifier.classify(outcome.failure, phase, state.isCancelled))
        }

    private fun interrupted() {
        state.cancel()
        escalation.interrupt(session)
    }
}
