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
import com.davils.kostgres.core.internal.connector.Handshake
import com.davils.kostgres.core.internal.connector.JdbcConnector
import com.davils.kostgres.core.internal.connector.SealedDataSource
import com.davils.kostgres.core.internal.credentials.CredentialsCache
import com.davils.kostgres.core.internal.driver.DriverAddress
import com.davils.kostgres.core.internal.driver.DriverProperties
import com.davils.kostgres.core.internal.driver.NodeRole
import com.davils.kostgres.core.internal.pool.HikariSettings
import com.davils.kostgres.core.internal.pool.JdbcPool
import com.davils.kostgres.core.internal.pool.PoolApi
import com.davils.kostgres.core.internal.tls.SocketFactoryRegistry
import com.davils.kostgres.core.tenancy.TenancyMode

internal object DatabaseWiring {
    fun seams(configuration: DatabaseConfiguration, credentials: CredentialsCache): DatabaseSeams {
        HikariSettings.requireNoConfigurationFile()
        val token = configuration.tls.context?.takeIf { configuration.tls.isEnabled }?.let(SocketFactoryRegistry::register)
        val handshake = Handshake(isRoleRestricted = configuration.tenancy.mode == TenancyMode.Row)
        val primary = connector(configuration, configuration.endpoint.addresses, NodeRole.Primary, token, handshake)
        val replicas = configuration.replicas.addresses.mapIndexed { index, address ->
            val replica = connector(configuration, listOf(address), NodeRole.Replica, token, handshake)
            pooled("${configuration.name}-replica-${index + 1}", configuration, replica, credentials)
        }
        return DatabaseSeams(
            primary = pooled(configuration.name, configuration, primary, credentials),
            replicas = replicas,
            handshake = handshake,
            connector = primary,
            release = { token?.let(SocketFactoryRegistry::release) },
        )
    }

    private fun connector(
        configuration: DatabaseConfiguration,
        addresses: List<ServerAddress>,
        role: NodeRole,
        token: String?,
        handshake: Handshake,
    ): JdbcConnector = JdbcConnector(
        address = DriverAddress.of(addresses, configuration.endpoint.database),
        properties = DriverProperties.of(configuration, role, token),
        handshake = handshake,
        hasClientIdentity = configuration.tls.hasClientIdentity,
    )

    private fun pooled(
        name: String,
        configuration: DatabaseConfiguration,
        connector: JdbcConnector,
        credentials: CredentialsCache,
    ): PoolApi {
        val source = SealedDataSource(connector, credentials)
        return JdbcPool(HikariSettings.of(name, configuration.pool, source))
    }
}
