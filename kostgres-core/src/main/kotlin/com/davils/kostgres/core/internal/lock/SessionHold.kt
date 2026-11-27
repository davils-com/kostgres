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

package com.davils.kostgres.core.internal.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.driver.blocking
import com.davils.kostgres.core.internal.node.Node
import com.davils.kostgres.core.internal.session.SessionApi
import com.davils.kostgres.core.internal.transaction.AdvisoryLocks
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.sql.Connection

internal class SessionHold(
    private val node: Node,
    private val session: SessionApi,
    private val dispatcher: CoroutineDispatcher,
    private val classifier: FailureClassifier,
) {
    private var isBroken: Boolean = false

    suspend fun tryLock(key: LockKey, mode: LockMode): Outcome<Boolean, DatabaseFailure> =
        asked { connection -> AdvisoryLocks.attemptSession(connection, key, mode) }

    suspend fun ping(): Outcome<Unit, DatabaseFailure> = asked(::pinged)

    suspend fun release(key: LockKey?, mode: LockMode) {
        withContext(NonCancellable) {
            val isUnlocked = key == null || isReleased(key, mode)
            node.pool.release(session, isReusable = isUnlocked && !isBroken)
        }
    }

    private suspend fun isReleased(key: LockKey, mode: LockMode): Boolean {
        if (isBroken) return false
        val released = asked { connection -> AdvisoryLocks.releaseSession(connection, key, mode) }
        return released is Outcome.Success && released.value
    }

    private suspend fun <T> asked(question: (Connection) -> T): Outcome<T, DatabaseFailure> {
        val outcome = blocking(dispatcher = dispatcher, onCancel = ::broken) { session.run(question) }
        return when (outcome) {
            is DriverOutcome.Done -> Outcome.Success(outcome.value)
            is DriverOutcome.Failed -> failed(classifier.classify(outcome.failure, Phase.Execute))
        }
    }

    private fun failed(failure: DatabaseFailure): Outcome<Nothing, DatabaseFailure> {
        isBroken = true
        return Outcome.Failure(failure)
    }

    private fun pinged(connection: Connection) {
        connection.createStatement().use { statement -> statement.execute(PING) }
    }

    private fun broken() {
        isBroken = true
        session.abort()
    }

    private companion object {
        private const val PING: String = "select 1"
    }
}
