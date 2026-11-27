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

package com.davils.kostgres.environment

import com.davils.knot.environment.Environment
import com.davils.konnect.core.port.Port
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.connection.ConnectionBuilder
import com.davils.kostgres.core.endpoint.EndpointBuilder
import com.davils.kostgres.core.endpoint.ServerAddress
import com.davils.kostgres.core.tls.ChannelBinding
import com.davils.kostgres.core.tls.TlsBuilder
import com.davils.kostgres.core.tls.TlsNegotiation
import com.davils.krypt.core.SecretText

private const val DEFAULT_HOST: String = "localhost"

/**
 * Describes the database from the standard variables of libpq in [environment], as [PostgresEnvironment] lists them:
 * the hosts and ports, the database, the role and its password, TLS, the application name and the connect timeout.
 * What a variable leaves out keeps the default of the builder. The endpoint, TLS and the connection are declared
 * here once, so what code adds to them, such as the TLS context, goes into [configureEndpoint], [configureTls] and
 * [configureConnection], which run after the variables were applied; the other options are set as usual.
 *
 * `PGSSLMODE=disable` turns TLS off, but a password still needs `isPlaintextPasswordAllowed` set in code, so the
 * environment alone never sends a password in the clear.
 *
 * @receiver the builder of the database.
 * @param environment the environment, such as `Environment.SYSTEM` for the variables of the process.
 * @param configureEndpoint adds to the endpoint, such as the time between two checks of the hosts.
 * @param configureTls adds to TLS, such as the TLS context, which TLS needs unless it is off.
 * @param configureConnection adds to the connections, such as their timeouts.
 * @throws com.davils.kore.core.validation.report.ValidationException if a variable is missing or invalid; the report
 *   names the variable, never its value.
 * @throws IllegalArgumentException if `PGPORT` names neither one port nor one port for every host.
 * @since 1.0.0
 */
public fun DatabaseBuilder.fromEnvironment(
    environment: Environment,
    configureEndpoint: EndpointBuilder.() -> Unit = {},
    configureTls: TlsBuilder.() -> Unit = {},
    configureConnection: ConnectionBuilder.() -> Unit = {},
) {
    val settings = PostgresEnvironment.load(environment)
    val hosts = settings[PostgresEnvironment.host] ?: listOf(DEFAULT_HOST)
    val ports = portsOf(settings[PostgresEnvironment.port].orEmpty(), hosts.size)
    endpoint {
        host = hosts.first()
        port = ports.first()
        database = settings.require(PostgresEnvironment.database)
        val failovers = hosts.zip(ports).drop(1)
        failovers.forEach { (failover, failoverPort) -> failover(host = failover, port = failoverPort) }
        configureEndpoint()
    }
    credentials(
        user = settings.require(PostgresEnvironment.user),
        password = settings[PostgresEnvironment.password]?.let(SecretText::of),
    )
    settings[PostgresEnvironment.applicationName]?.let { name -> applicationName = name }
    connection {
        settings[PostgresEnvironment.connectTimeout]?.let { timeout -> connectTimeout = timeout }
        configureConnection()
    }
    tls {
        isDisabled = settings[PostgresEnvironment.sslMode] == PostgresEnvironment.DISABLED
        settings[PostgresEnvironment.sslNegotiation]?.let { name -> negotiation = negotiationOf(name) }
        settings[PostgresEnvironment.channelBinding]?.let { name -> channelBinding = bindingOf(name) }
        configureTls()
    }
}

private fun portsOf(ports: List<String>, hosts: Int): List<Port> {
    require(ports.size <= 1 || ports.size == hosts) { "PGPORT names one port, or one port for every host" }
    val parsed = ports.map(Port::parse).ifEmpty { listOf(ServerAddress.DEFAULT_PORT) }
    return parsed.takeIf { parsed.size == hosts } ?: List(hosts) { parsed.first() }
}

private fun negotiationOf(name: String): TlsNegotiation =
    TlsNegotiation.entries.first { entry -> entry.name.lowercase() == name }

private fun bindingOf(name: String): ChannelBinding =
    ChannelBinding.entries.first { entry -> entry.name.lowercase() == name }
