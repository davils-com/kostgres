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

package com.davils.kostgres.core.internal.connector

import com.davils.kostgres.core.internal.credentials.CredentialsCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.PrintWriter
import java.sql.Connection
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import java.util.logging.Logger
import javax.sql.DataSource

internal class SealedDataSource(
    private val connector: ConnectorApi,
    private val credentials: CredentialsCache,
    private val observed: Observed,
    private val overrides: Map<String, String> = emptyMap(),
) : DataSource {
    private val reported = MutableStateFlow(ConnectFailure.NONE)
    private var writer: PrintWriter? = null
    private var timeout: Int = 0

    val failures: StateFlow<ConnectFailure> = reported.asStateFlow()

    @Suppress("MissingUseCall")
    override fun getConnection(): Connection {
        val mark = observed.timeSource.markNow()
        try {
            val current = credentials.usable ?: throw SQLException(NO_CREDENTIALS, UNABLE_TO_CONNECT)
            val connection = connector.connect(current, overrides)
            observed.observer.opened(observed.node, mark.elapsedNow(), observed.version().orEmpty())
            return connection
        } catch (failed: SQLException) {
            reported.update { last -> ConnectFailure(sequence = last.sequence + 1, cause = failed) }
            observed.observer.failed(observed.node, mark.elapsedNow(), failed)
            throw failed
        }
    }

    override fun getConnection(username: String?, password: String?): Connection = connection

    override fun getLogWriter(): PrintWriter? = writer

    override fun setLogWriter(out: PrintWriter?) {
        writer = out
    }

    override fun setLoginTimeout(seconds: Int) {
        timeout = seconds
    }

    override fun getLoginTimeout(): Int = timeout

    override fun getParentLogger(): Logger = throw SQLFeatureNotSupportedException(NO_LOGGER)

    override fun <T : Any?> unwrap(type: Class<T>): T {
        if (type.isInstance(this)) return type.cast(this)
        throw SQLException(NOT_A_WRAPPER)
    }

    override fun isWrapperFor(type: Class<*>): Boolean = type.isInstance(this)

    private companion object {
        private const val NO_CREDENTIALS: String = "The database has no credentials that are still valid"
        private const val UNABLE_TO_CONNECT: String = "08001"
        private const val NO_LOGGER: String = "Kostgres never logs"
        private const val NOT_A_WRAPPER: String = "The data source of Kostgres wraps nothing"
    }
}
