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

package com.davils.kostgres.migration.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.credentials.Credentials
import java.io.PrintWriter
import java.sql.Connection
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import java.util.logging.Logger
import javax.sql.DataSource

@OptIn(DavilsInternal::class)
internal class SessionDataSource(private val database: Database, private val credentials: Credentials) : DataSource {
    private var writer: PrintWriter? = null
    private var timeout: Int = 0

    @Suppress("MissingUseCall")
    override fun getConnection(): Connection = database.sessions.connectNow(credentials)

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
        private const val NO_LOGGER: String = "Kostgres never logs"
        private const val NOT_A_WRAPPER: String = "The data source of the migrator wraps nothing"
    }
}
