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

import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.proxyOf
import com.davils.kostgres.core.internal.connector.ConnectFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.session.SessionApi
import com.zaxxer.hikari.HikariConfig
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.MutableStateFlow
import java.sql.SQLException
import javax.sql.DataSource

private const val CONNECTION_TIMEOUT: Long = 250

private fun configOf(source: DataSource): HikariConfig {
    val config = HikariConfig()
    config.dataSource = source
    config.maximumPoolSize = 1
    config.minimumIdle = 0
    config.initializationFailTimeout = -1
    config.connectionTimeout = CONNECTION_TIMEOUT
    return config
}

class JdbcPoolTest : FunSpec({
    context("a pool of HikariCP") {
        test("lends sessions, counts them and evicts them softly once started") {
            val source = proxyOf(DataSource::class.java, mapOf("getConnection" to { _ -> fakeConnection() }))
            val pool = JdbcPool(configOf(source), MutableStateFlow(ConnectFailure.NONE))
            pool.sizes() shouldBe PoolSizes(open = 0, idle = 0)
            pool.retire()
            val borrowed = pool.borrow().shouldBeInstanceOf<DriverOutcome.Done<*>>()
            pool.sizes().open shouldBe 1
            pool.retire()
            (borrowed.value as? SessionApi)?.close()
            pool.close()
        }

        test("refuses a borrow when the driver fails or the pool cannot start") {
            val failing = proxyOf(
                DataSource::class.java,
                mapOf("getConnection" to { _ -> throw SQLException("refused", "08001") }),
            )
            val refused = JdbcPool(configOf(failing), MutableStateFlow(ConnectFailure.NONE))
            refused.borrow().shouldBeInstanceOf<DriverOutcome.Failed>()
            refused.close()
            val unstartable = JdbcPool(HikariConfig(), MutableStateFlow(ConnectFailure.NONE))
            unstartable.borrow().shouldBeInstanceOf<DriverOutcome.Failed>()
            unstartable.close()
        }
    }
})
