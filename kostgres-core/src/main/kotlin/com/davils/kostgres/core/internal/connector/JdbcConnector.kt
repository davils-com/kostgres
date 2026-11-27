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

import com.davils.kore.core.failure.rethrowIfFatal
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.internal.driver.DriverAddress
import com.davils.kostgres.core.internal.driver.DriverProperties
import com.davils.kostgres.core.internal.driver.HandshakeRefusal
import com.davils.kostgres.core.internal.tls.SealedSocketFactory
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsContext
import org.postgresql.jdbc.PgConnection
import org.postgresql.util.HostSpec
import java.sql.Connection
import java.sql.SQLException
import java.util.Properties

internal class JdbcConnector(
    private val address: DriverAddress,
    private val properties: Map<String, String>,
    private val handshake: Handshake,
    private val tls: TlsContext?,
    private val hasClientIdentity: Boolean,
    private val status: HostStatus,
) : ConnectorApi {
    @Suppress("MissingUseCall")
    override fun connect(credentials: Credentials, overrides: Map<String, String>): Connection {
        val login = loginOf(credentials)
        val failures = mutableListOf<SQLException>()
        val hosts = status.ordered(address.hosts)
        val connection = hosts.firstNotNullOfOrNull { host ->
            val sealed = sealedOf(host = host, login = login, overrides = overrides)
            opened(host = host, sealed = sealed, failures = failures)
        }
        return connection ?: throw decisive(failures)
    }

    fun loginOf(credentials: Credentials): Map<String, String> = when (credentials) {
        is Credentials.Password -> login(credentials, credentials.password, DriverProperties.SCRAM)
        is Credentials.Token -> tokenLogin(credentials)
        is Credentials.Certificate -> certificateLogin(credentials)
    }

    private fun tokenLogin(credentials: Credentials.Token): Map<String, String> {
        if (tls == null) throw HandshakeRefusal(UnsupportedReason.TokenWithoutTls)
        return login(credentials, credentials.token, DriverProperties.CLEARTEXT)
    }

    private fun certificateLogin(credentials: Credentials.Certificate): Map<String, String> {
        if (!hasClientIdentity) throw HandshakeRefusal(UnsupportedReason.NoClientCertificate)
        return DriverProperties.authenticated(
            user = credentials.user,
            password = "",
            requirement = DriverProperties.NO_AUTHENTICATION,
        )
    }

    private fun login(credentials: Credentials, secret: SecretText, requirement: String): Map<String, String> {
        val revealed = secret.reveal { characters -> String(characters) }
        return DriverProperties.authenticated(user = credentials.user, password = revealed, requirement = requirement)
    }

    fun sealedOf(host: HostSpec, login: Map<String, String>, overrides: Map<String, String>): Properties {
        val sealed = Properties()
        address.propertiesOf(host).forEach { (name, value) -> sealed.setProperty(name, value) }
        properties.forEach { (name, value) -> sealed.setProperty(name, value) }
        overrides.forEach { (name, value) -> sealed.setProperty(name, value) }
        login.forEach { (name, value) -> sealed.setProperty(name, value) }
        tls?.let { context -> sealed[SealedSocketFactory.CONTEXT_PROPERTY] = context }
        return sealed
    }

    private fun opened(host: HostSpec, sealed: Properties, failures: MutableList<SQLException>): Connection? {
        try {
            val connection = checked(PgConnection(arrayOf(host), sealed, address.url))
            status.succeeded(host)
            return connection
        } catch (failed: SQLException) {
            status.failed(host)
            failures += failed
            return null
        }
    }

    private fun decisive(failures: List<SQLException>): SQLException {
        val refusal = failures.firstOrNull { failure -> failure is HandshakeRefusal }
        val decisive = refusal ?: failures.last()
        failures.filter { failure -> failure !== decisive }.forEach(decisive::addSuppressed)
        return decisive
    }

    private fun checked(connection: Connection): Connection {
        var isChecked = false
        try {
            handshake.check(connection)
            isChecked = true
            return connection
        } finally {
            if (!isChecked) discard(connection)
        }
    }

    private fun discard(connection: Connection) {
        try {
            connection.close()
        } catch (ignored: SQLException) {
            ignored.rethrowIfFatal()
        }
    }
}
