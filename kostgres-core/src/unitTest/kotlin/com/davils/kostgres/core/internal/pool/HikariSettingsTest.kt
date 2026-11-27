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

import com.davils.kostgres.core.fixture.configured
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import java.lang.reflect.Proxy
import javax.sql.DataSource
import kotlin.time.TimeSource

private val source: DataSource = DataSource::class.java.let { type ->
    Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ -> null } as DataSource
}

class HikariSettingsTest : FunSpec({
    context("the settings of a pool") {
        test("hand the housekeeping to the scheduler of the database and create connections on virtual threads") {
            val scheduler = PoolScheduler(CoroutineScope(Job()), StandardTestDispatcher(), TimeSource.Monotonic)
            try {
                val settings = HikariSettings.of(
                    name = "orders",
                    configuration = configured().pool,
                    source = source,
                    scheduler = scheduler,
                )
                val thread = settings.threadFactory.newThread {}

                settings.scheduledExecutor shouldBeSameInstanceAs scheduler
                thread.isVirtual shouldBe true
                thread.name shouldBe "kostgres-orders-0"
            } finally {
                scheduler.shutdownNow()
            }
        }

        test("never register with JMX and open connections lazily") {
            val scheduler = PoolScheduler(CoroutineScope(Job()), StandardTestDispatcher(), TimeSource.Monotonic)
            try {
                val settings = HikariSettings.of(
                    name = "orders",
                    configuration = configured().pool,
                    source = source,
                    scheduler = scheduler,
                )

                settings.isRegisterMbeans shouldBe false
                settings.initializationFailTimeout shouldBe -1L
                settings.dataSource shouldBeSameInstanceAs source
            } finally {
                scheduler.shutdownNow()
            }
        }
    }

    context("the configuration file of HikariCP") {
        test("refuses to start while the system property is set") {
            shouldThrow<IllegalStateException> {
                HikariSettings.requireNoConfigurationFile { name ->
                    "/etc/hikari.properties".takeIf {
                        name ==
                            HikariSettings.CONFIGURATION_FILE
                    }
                }
            }
        }

        test("starts while it is not set") {
            HikariSettings.requireNoConfigurationFile { null }
        }
    }
})
