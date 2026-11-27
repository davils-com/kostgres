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

package com.davils.kostgres.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.contained
import com.davils.kore.core.failure.rethrowIfFatal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.internal.connector.ConnectorApi
import com.davils.kostgres.core.internal.credentials.CredentialsCache
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.driver.JdbcFailures
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.SQLException

/**
 * The sessions of a database outside of its pools, for the modules of Kostgres that hold a session for long or drive
 * a connection themselves, such as the listener of notifications or the migrator. Every connection goes through the
 * sealed driver path and the handshake of the database; the caller owns it and closes it.
 *
 * @since 1.0.0
 */
@DavilsInternal
public class Sessions internal constructor(
    private val connector: ConnectorApi,
    private val credentials: CredentialsCache,
    private val classifier: FailureClassifier,
    private val dispatcher: CoroutineDispatcher,
    private val refusal: () -> DatabaseFailure?,
) {
    /**
     * Opens a connection of its own on the primary.
     *
     * @param credentials the credentials to log in with, such as those of the owner of a schema, or `null` for the
     *   credentials of the database.
     * @return the connection; `Unsupported` behind a pooler in transaction mode, which keeps no session; `Closed`
     *   after the database was closed; or why the connection could not be opened.
     * @since 1.0.0
     */
    @Suppress("MissingUseCall")
    public suspend fun dedicated(credentials: Credentials? = null): Outcome<Connection, DatabaseFailure> {
        val refused = refusal()
        if (refused != null) return Outcome.Failure(refused)
        val login = credentials ?: this.credentials.current()
        var late: Connection? = null
        var isHanded = false
        try {
            val opened = withContext(NonCancellable + dispatcher) {
                contained { connector.connect(login) }.onSuccess { connection -> late = connection }
            }
            currentCoroutineContext().ensureActive()
            isHanded = true
            return opened.fold(onSuccess = { connection -> Outcome.Success(connection) }, onFailure = ::unopened)
        } finally {
            if (!isHanded) late?.let { connection -> contained { connection.close() } }
        }
    }

    /**
     * Opens a connection of its own on the primary and blocks until it is open, for engines that ask for
     * connections on a thread of their own, such as Flyway. Call it on the dispatcher of the database only.
     *
     * @param credentials the credentials to log in with.
     * @return the connection.
     * @throws SQLException if the connection cannot be opened or its handshake refuses the server or the role, and
     *   also behind a pooler in transaction mode or after the database was closed.
     * @since 1.0.0
     */
    @Suppress("MissingUseCall")
    public fun connectNow(credentials: Credentials): Connection {
        if (refusal() != null) throw SQLException(NO_SESSION, NO_SESSION_STATE)
        return connector.connect(credentials)
    }

    /**
     * The credentials the database logs in with now, fetched again if they are due.
     *
     * @return the credentials.
     * @throws Throwable whatever the provider of the credentials throws.
     * @since 1.0.0
     */
    public suspend fun currentCredentials(): Credentials = credentials.current()

    /**
     * Classifies a failure of the driver as every call of the database does.
     *
     * @param exception the failure of the driver.
     * @param phase where the failure happened.
     * @return the failure.
     * @since 1.0.0
     */
    public fun failureOf(exception: SQLException, phase: Phase): DatabaseFailure =
        classifier.classify(JdbcFailures.of(exception), phase)

    override fun toString(): String = "Sessions"

    private fun unopened(failure: Throwable): Outcome<Connection, DatabaseFailure> {
        failure.rethrowIfFatal()
        if (failure !is SQLException) throw failure
        return Outcome.Failure(failureOf(failure, Phase.Connect))
    }

    private companion object {
        private const val NO_SESSION: String = "The database is closed or keeps no session behind a pooler"
        private const val NO_SESSION_STATE: String = "08003"
    }
}
