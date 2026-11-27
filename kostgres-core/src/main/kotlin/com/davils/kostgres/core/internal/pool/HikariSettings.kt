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

import com.davils.kostgres.core.pool.PoolConfiguration
import com.zaxxer.hikari.HikariConfig
import java.util.Properties
import javax.sql.DataSource
import kotlin.time.Duration

internal object HikariSettings {
    const val CONFIGURATION_FILE: String = "hikaricp.configurationFile"
    private const val THREAD_PREFIX: String = "kostgres-"
    private const val LAZY: Long = -1
    private const val REFUSED: String =
        "The system property hikaricp.configurationFile is set, which would make HikariCP read a file; Kostgres " +
            "configures its pools in code only and refuses to start while it is set"

    fun requireNoConfigurationFile(lookup: (String) -> String? = System::getProperty) {
        check(lookup(CONFIGURATION_FILE) == null) { REFUSED }
    }

    fun of(
        name: String,
        configuration: PoolConfiguration,
        source: DataSource,
        scheduler: PoolScheduler,
    ): HikariConfig {
        val threads = Thread.ofVirtual().name("$THREAD_PREFIX$name-", 0)
        requireNoConfigurationFile()
        val settings = HikariConfig(Properties())
        settings.scheduledExecutor = scheduler
        settings.threadFactory = threads.factory()
        settings.dataSource = source
        settings.poolName = name
        settings.maximumPoolSize = configuration.maxSize
        settings.minimumIdle = configuration.idle
        settings.connectionTimeout = millisecondsOf(configuration.borrowTimeout)
        settings.validationTimeout = millisecondsOf(configuration.validationTimeout)
        settings.maxLifetime = millisecondsOf(configuration.maxLifetime)
        settings.idleTimeout = millisecondsOf(configuration.idleTimeout)
        settings.keepaliveTime = millisecondsOf(configuration.keepalive)
        settings.leakDetectionThreshold = millisecondsOf(configuration.leakDetection ?: Duration.ZERO)
        settings.initializationFailTimeout = LAZY
        settings.isRegisterMbeans = false
        settings.isAutoCommit = true
        return settings
    }

    private fun millisecondsOf(duration: Duration): Long = duration.inWholeMilliseconds
}
