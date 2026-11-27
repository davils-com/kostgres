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

package com.davils.kostgres.core.internal.resilience

import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.SqlClass
import com.davils.kostgres.core.failure.TimeoutKind

internal object RetryPolicy {
    private val RETRIED: Set<Condition> = setOf(
        Condition.TransactionRollback,
        Condition.SerializationFailure,
        Condition.DeadlockDetected,
        Condition.ReadOnlyTransaction,
        Condition.DiskFull,
        Condition.OutOfMemory,
        Condition.TooManyConnections,
        Condition.ConfigurationLimitExceeded,
        Condition.AdminShutdown,
        Condition.CrashShutdown,
        Condition.CannotConnectNow,
        Condition.IdleSessionTimeout,
    )

    private val FAULTY: Set<SqlClass> = setOf(
        SqlClass.ConnectionException,
        SqlClass.InsufficientResources,
        SqlClass.OperatorIntervention,
        SqlClass.SystemError,
    )

    fun isRetryable(failure: DatabaseFailure): Boolean = when (failure) {
        is DatabaseFailure.Server -> failure.condition in RETRIED

        is DatabaseFailure.Connection -> failure.phase != Phase.Commit

        is DatabaseFailure.Timeout, is DatabaseFailure.Rejected, is DatabaseFailure.Tls,
        is DatabaseFailure.Unsupported, is DatabaseFailure.Incompatible, is DatabaseFailure.Invalid,
        DatabaseFailure.NoReplica, DatabaseFailure.NoTenant, DatabaseFailure.ForeignTenant, DatabaseFailure.Closed,
        -> false
    }

    fun isRolledBack(failure: DatabaseFailure): Boolean =
        failure is DatabaseFailure.Server && failure.state.sqlClass == SqlClass.TransactionRollback

    fun isServerFault(failure: DatabaseFailure): Boolean = when (failure) {
        is DatabaseFailure.Server -> failure.state.sqlClass in FAULTY

        is DatabaseFailure.Connection, is DatabaseFailure.Tls -> true

        is DatabaseFailure.Timeout -> failure.kind == TimeoutKind.Socket

        is DatabaseFailure.Rejected, is DatabaseFailure.Unsupported, is DatabaseFailure.Incompatible,
        is DatabaseFailure.Invalid, DatabaseFailure.NoReplica, DatabaseFailure.NoTenant, DatabaseFailure.ForeignTenant,
        DatabaseFailure.Closed,
        -> false
    }
}
