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
import com.davils.kostgres.core.internal.driver.DriverProperties
import com.davils.kostgres.core.internal.driver.HandshakeRefusal
import org.postgresql.Driver
import java.sql.Connection
import java.sql.SQLException
import java.util.Properties

internal class JdbcConnector(
    private val address: String,
    private val properties: Map<String, String>,
    private val handshake: Handshake,
    private val hasClientIdentity: Boolean,
) : ConnectorApi {
    private val driver = Driver()

    override fun connect(credentials: Credentials, overrides: Map<String, String>): Connection {
        val password = credentials.password
        if (password == null && !hasClientIdentity) throw HandshakeRefusal(UnsupportedReason.NoClientCertificate)
        val revealed = password?.reveal { characters -> String(characters) }
        val all = propertiesOf(DriverProperties.authenticated(credentials.user, revealed), overrides)
        val connection = driver.connect(address, all) ?: throw SQLException(UNKNOWN_ADDRESS, UNABLE_TO_CONNECT)
        return checked(connection)
    }

    private fun checked(connection: Connection): Connection {
        try {
            handshake.check(connection)
            return connection
        } catch (refused: Throwable) {
            refused.rethrowIfFatal()
            connection.close()
            throw refused
        }
    }

    private fun propertiesOf(login: Map<String, String>, overrides: Map<String, String>): Properties {
        val all = Properties()
        properties.forEach { (name, value) -> all.setProperty(name, value) }
        overrides.forEach { (name, value) -> all.setProperty(name, value) }
        login.forEach { (name, value) -> all.setProperty(name, value) }
        return all
    }

    private companion object {
        private const val UNKNOWN_ADDRESS: String = "The driver does not accept the address of the database"
        private const val UNABLE_TO_CONNECT: String = "08001"
    }
}
