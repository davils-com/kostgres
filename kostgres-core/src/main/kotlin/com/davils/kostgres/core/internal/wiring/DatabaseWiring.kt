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

package com.davils.kostgres.core.internal.wiring

import com.davils.kostgres.core.DatabaseConfiguration
import com.davils.kostgres.core.endpoint.ServerAddress
import com.davils.kostgres.core.internal.connector.ConnectObserver
import com.davils.kostgres.core.internal.connector.Handshake
import com.davils.kostgres.core.internal.connector.HostStatus
import com.davils.kostgres.core.internal.connector.JdbcConnector
import com.davils.kostgres.core.internal.connector.Observed
import com.davils.kostgres.core.internal.connector.SealedDataSource
import com.davils.kostgres.core.internal.credentials.CredentialsCache
import com.davils.kostgres.core.internal.driver.DriverAddress
import com.davils.kostgres.core.internal.driver.DriverProperties
import com.davils.kostgres.core.internal.node.NodeNames
import com.davils.kostgres.core.internal.pool.HikariSettings
import com.davils.kostgres.core.internal.pool.JdbcPool
import com.davils.kostgres.core.internal.pool.PoolApi
import com.davils.kostgres.core.internal.pool.PoolScheduler
import com.davils.kostgres.core.tenancy.TenancyMode

internal object DatabaseWiring {
    fun seams(
        configuration: DatabaseConfiguration,
        credentials: CredentialsCache,
        scheduler: PoolScheduler,
        observer: ConnectObserver,
    ): DatabaseSeams {
        HikariSettings.requireNoConfigurationFile()
        val isRoleRestricted = configuration.tenancy.mode != TenancyMode.Disabled
        val handshake = Handshake(isRoleRestricted = isRoleRestricted, isWritable = true)
        val primary = connector(configuration, configuration.endpoint.addresses, handshake)
        val replicas = configuration.replicas.addresses.mapIndexed { index, address ->
            val reading = Handshake(isRoleRestricted = isRoleRestricted, isWritable = false)
            val replica = connector(configuration, listOf(address), reading)
            val observed = Observed(
                node = NodeNames.replica(index),
                observer = observer,
                timeSource = configuration.telemetry.timeSource,
                version = { reading.facts?.version },
            )
            pooled(
                name = "${configuration.name}-${NodeNames.replica(index)}",
                configuration = configuration,
                source = SealedDataSource(connector = replica, credentials = credentials, observed = observed),
                scheduler = scheduler,
            )
        }
        val observed = Observed(
            node = NodeNames.PRIMARY,
            observer = observer,
            timeSource = configuration.telemetry.timeSource,
            version = { handshake.facts?.version },
        )
        return DatabaseSeams(
            primary = pooled(
                name = configuration.name,
                configuration = configuration,
                source = SealedDataSource(connector = primary, credentials = credentials, observed = observed),
                scheduler = scheduler,
            ),
            replicas = replicas,
            handshake = handshake,
            connector = primary,
        )
    }

    private fun connector(
        configuration: DatabaseConfiguration,
        addresses: List<ServerAddress>,
        handshake: Handshake,
    ): JdbcConnector = JdbcConnector(
        address = DriverAddress(addresses, configuration.endpoint.database),
        properties = DriverProperties.of(configuration),
        handshake = handshake,
        tls = configuration.tls.context?.takeIf { configuration.tls.isEnabled },
        hasClientIdentity = configuration.tls.hasClientIdentity,
        status = HostStatus(configuration.endpoint.hostRecheck, configuration.telemetry.timeSource),
    )

    private fun pooled(
        name: String,
        configuration: DatabaseConfiguration,
        source: SealedDataSource,
        scheduler: PoolScheduler,
    ): PoolApi {
        val settings = HikariSettings.of(
            name = name,
            configuration = configuration.pool,
            source = source,
            scheduler = scheduler,
        )
        return JdbcPool(settings, source.failures)
    }
}
