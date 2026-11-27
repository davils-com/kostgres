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

import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.LockMode
import java.sql.Connection

internal object AdvisoryLocks {
    private val WAITING: Map<LockMode, String> = mapOf(
        LockMode.Exclusive to "select pg_advisory_xact_lock(?)",
        LockMode.Shared to "select pg_advisory_xact_lock_shared(?)",
    )

    private val TRYING: Map<LockMode, String> = mapOf(
        LockMode.Exclusive to "select pg_try_advisory_xact_lock(?)",
        LockMode.Shared to "select pg_try_advisory_xact_lock_shared(?)",
    )

    private val SESSION_TRYING: Map<LockMode, String> = mapOf(
        LockMode.Exclusive to "select pg_try_advisory_lock(?)",
        LockMode.Shared to "select pg_try_advisory_lock_shared(?)",
    )

    private val SESSION_RELEASING: Map<LockMode, String> = mapOf(
        LockMode.Exclusive to "select pg_advisory_unlock(?)",
        LockMode.Shared to "select pg_advisory_unlock_shared(?)",
    )

    fun acquire(connection: Connection, key: LockKey, mode: LockMode) {
        connection.prepareStatement(WAITING.getValue(mode)).use { statement ->
            statement.setLong(1, key.value)
            statement.execute()
        }
    }

    fun attempt(connection: Connection, key: LockKey, mode: LockMode): Boolean =
        answer(connection, TRYING.getValue(mode), key)

    fun attemptSession(connection: Connection, key: LockKey, mode: LockMode): Boolean =
        answer(connection, SESSION_TRYING.getValue(mode), key)

    fun releaseSession(connection: Connection, key: LockKey, mode: LockMode): Boolean =
        answer(connection, SESSION_RELEASING.getValue(mode), key)

    private fun answer(connection: Connection, sql: String, key: LockKey): Boolean =
        connection.prepareStatement(sql).use { statement ->
            statement.setLong(1, key.value)
            statement.executeQuery().use { rows -> rows.next() && rows.getBoolean(1) }
        }
}
