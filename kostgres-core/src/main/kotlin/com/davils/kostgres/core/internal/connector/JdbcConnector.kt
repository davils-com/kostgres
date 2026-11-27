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
import com.davils.krypt.tls.TlsContext
import org.postgresql.jdbc.PgConnection
import java.sql.Connection
import java.sql.SQLException
import java.util.Properties

internal class JdbcConnector(
    private val address: DriverAddress,
    private val properties: Map<String, String>,
    private val handshake: Handshake,
    private val tls: TlsContext?,
    private val hasClientIdentity: Boolean,
) : ConnectorApi {
    override fun connect(credentials: Credentials, overrides: Map<String, String>): Connection {
        val password = credentials.password
        if (password == null && !hasClientIdentity) throw HandshakeRefusal(UnsupportedReason.NoClientCertificate)
        val revealed = password?.reveal { characters -> String(characters) }
        val login = DriverProperties.authenticated(user = credentials.user, password = revealed)
        val sealed = sealedOf(login = login, overrides = overrides)
        val connection = PgConnection(address.hosts.toTypedArray(), sealed, address.url)
        return checked(connection)
    }

    fun sealedOf(login: Map<String, String>, overrides: Map<String, String>): Properties {
        val sealed = Properties()
        address.properties.forEach { (name, value) -> sealed.setProperty(name, value) }
        properties.forEach { (name, value) -> sealed.setProperty(name, value) }
        overrides.forEach { (name, value) -> sealed.setProperty(name, value) }
        login.forEach { (name, value) -> sealed.setProperty(name, value) }
        tls?.let { context -> sealed[SealedSocketFactory.CONTEXT_PROPERTY] = context }
        return sealed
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
