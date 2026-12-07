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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kostgres.core.internal.transaction

import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.SqlClass
import com.davils.kostgres.core.failure.TimeoutKind
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.update

internal class TransactionState {
    private val first = AtomicReference<DatabaseFailure?>(null)
    private val poisoned = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private val consumed = AtomicBoolean(false)
    private val savepoints = AtomicInt(0)

    val failure: DatabaseFailure? get() = first.load()

    val isPoisoned: Boolean get() = poisoned.load()

    val isCancelled: Boolean get() = cancelled.load()

    val isReplayable: Boolean get() = !consumed.load()

    fun fail(failure: DatabaseFailure) {
        first.update { recorded -> recorded ?: failure }
        if (endsSession(failure)) poison()
    }

    fun recover() {
        if (poisoned.load()) return
        first.store(null)
    }

    fun poison() {
        poisoned.store(true)
    }

    fun cancel() {
        cancelled.store(true)
        fail(CANCELLED)
        poison()
    }

    fun consume() {
        consumed.store(true)
    }

    fun nextSavepoint(): String = SAVEPOINT_PREFIX + savepoints.incrementAndFetch()

    companion object {
        private const val SAVEPOINT_PREFIX: String = "kostgres_savepoint_"
        private val CANCELLED: DatabaseFailure = DatabaseFailure.Connection(Phase.Execute)

        private val FATAL: Set<Condition> = setOf(
            Condition.AdminShutdown,
            Condition.CrashShutdown,
            Condition.CannotConnectNow,
            Condition.DatabaseDropped,
            Condition.IdleSessionTimeout,
            Condition.ReadOnlyTransaction,
        )

        private val ENDING_TIMEOUTS: Set<TimeoutKind> = setOf(
            TimeoutKind.Socket,
            TimeoutKind.IdleInTransaction,
            TimeoutKind.Transaction,
        )

        fun endsSession(failure: DatabaseFailure): Boolean = when (failure) {
            is DatabaseFailure.Server -> {
                failure.condition in FATAL ||
                    failure.state.sqlClass == SqlClass.ConnectionException
            }

            is DatabaseFailure.Timeout -> {
                failure.kind in ENDING_TIMEOUTS
            }

            is DatabaseFailure.Connection, is DatabaseFailure.Tls -> {
                true
            }

            is DatabaseFailure.Rejected, is DatabaseFailure.Unsupported, is DatabaseFailure.Incompatible,
            is DatabaseFailure.Invalid, DatabaseFailure.NoReplica, DatabaseFailure.NoTenant,
            DatabaseFailure.ForeignTenant, DatabaseFailure.Closed,
            -> {
                false
            }
        }
    }
}
