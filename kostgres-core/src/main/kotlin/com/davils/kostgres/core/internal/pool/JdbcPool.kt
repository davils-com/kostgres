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

package com.davils.kostgres.core.internal.pool

import com.davils.kore.core.failure.isolated
import com.davils.kostgres.core.internal.connector.ConnectFailure
import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.driver.JdbcFailures
import com.davils.kostgres.core.internal.session.JdbcSession
import com.davils.kostgres.core.internal.session.SessionApi
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.flow.StateFlow
import java.sql.Connection
import java.sql.SQLException

internal class JdbcPool(settings: HikariConfig, override val failures: StateFlow<ConnectFailure>) : PoolApi {
    private val dated = settings.dataSource?.let(::DatedDataSource)

    @Suppress("MissingUseCall")
    private val pool = lazy {
        settings.dataSource = dated
        HikariDataSource(settings)
    }

    @Suppress("MissingUseCall")
    override fun borrow(): DriverOutcome<SessionApi> {
        val borrowed = isolated {
            val source = pool.value
            JdbcSession(connection = current(source), evict = source::evictConnection)
        }
        return borrowed.fold(onSuccess = { session -> DriverOutcome.Done(session) }, onFailure = ::refusalOf)
    }

    @Suppress("MissingUseCall")
    private tailrec fun current(source: HikariDataSource): Connection {
        val connection = source.connection
        if (dated?.isOutdated(connection) != true) return connection
        source.evictConnection(connection)
        return current(source)
    }

    private fun refusalOf(failure: Throwable): DriverOutcome<SessionApi> {
        if (failure is SQLException) return DriverOutcome.Failed(JdbcFailures.ofBorrow(failure))
        return DriverOutcome.Failed(DriverFailure.Broken(failure.message))
    }

    override fun retire() {
        dated?.outdate()
        if (!pool.isInitialized()) return
        pool.value.hikariPoolMXBean?.softEvictConnections()
    }

    override fun sizes(): PoolSizes {
        if (!pool.isInitialized()) return PoolSizes(open = 0, idle = 0)
        val state = pool.value.hikariPoolMXBean
        return PoolSizes(open = state?.totalConnections ?: 0, idle = state?.idleConnections ?: 0)
    }

    override fun close() {
        if (pool.isInitialized()) pool.value.close()
    }
}
