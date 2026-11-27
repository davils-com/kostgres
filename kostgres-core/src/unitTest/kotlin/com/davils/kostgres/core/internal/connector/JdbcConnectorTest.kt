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

import com.davils.konnect.core.port.Port
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.endpoint.Host
import com.davils.kostgres.core.endpoint.ServerAddress
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.fixture.DATABASE
import com.davils.kostgres.core.fixture.TlsContexts
import com.davils.kostgres.core.internal.driver.DriverAddress
import com.davils.kostgres.core.internal.driver.HandshakeRefusal
import com.davils.kostgres.core.internal.tls.SealedSocketFactory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.util.Properties

private val PRIMARY: ServerAddress = ServerAddress(Host.parse("db-1.internal"), Port(5433))
private val FAILOVER: ServerAddress = ServerAddress(Host.parse("db-2.internal"))

private fun connector(hasClientIdentity: Boolean = false): JdbcConnector = JdbcConnector(
    address = DriverAddress(listOf(PRIMARY, FAILOVER), DATABASE),
    properties = mapOf(SSL_MODE to "verify-full", USER to "configured"),
    handshake = Handshake(isRoleRestricted = false),
    tls = TlsContexts.client,
    hasClientIdentity = hasClientIdentity,
)

private const val USER: String = "user"
private const val SSL_MODE: String = "sslmode"

private fun namesOf(properties: Properties): List<String> {
    val names = properties.propertyNames().toList()
    return names.map(Any::toString)
}

class JdbcConnectorTest : FunSpec({
    context("the sealed properties") {
        test("hold exactly what Kostgres put in and no defaults behind them") {
            val sealed = connector().sealedOf(login = mapOf(USER to "app", "password" to ""), overrides = emptyMap())

            namesOf(sealed) shouldContainExactlyInAnyOrder listOf(
                "PGHOST",
                "PGPORT",
                "PGDBNAME",
                SSL_MODE,
                USER,
                "password",
                SealedSocketFactory.CONTEXT_PROPERTY,
            )
            sealed.getProperty("user.name") shouldBe null
        }

        test("name every host and port of the endpoint in order") {
            val sealed = connector().sealedOf(login = emptyMap(), overrides = emptyMap())

            sealed.getProperty("PGHOST") shouldBe "db-1.internal,db-2.internal"
            sealed.getProperty("PGPORT") shouldBe "5433,5432"
            sealed.getProperty("PGDBNAME") shouldBe DATABASE
        }

        test("carry the TLS context itself, never a name to look it up by") {
            val sealed = connector().sealedOf(login = emptyMap(), overrides = emptyMap())

            sealed[SealedSocketFactory.CONTEXT_PROPERTY] shouldBeSameInstanceAs TlsContexts.client
            sealed.getProperty(SealedSocketFactory.CONTEXT_PROPERTY) shouldBe null
        }

        test("let the login win over overrides and overrides over the configuration") {
            val sealed = connector().sealedOf(
                login = mapOf(USER to "login"),
                overrides = mapOf(USER to "override", SSL_MODE to "x"),
            )

            sealed.getProperty(USER) shouldBe "login"
            sealed.getProperty(SSL_MODE) shouldBe "x"
        }
    }

    context("a connection") {
        test("without a password is refused before the network unless the client has a certificate") {
            val sealed = connector()
            val refused = shouldThrow<HandshakeRefusal> { sealed.connect(Credentials("app", null)).use { } }

            refused.reason shouldBe UnsupportedReason.NoClientCertificate
        }
    }

    context("the address") {
        test("brackets an IPv6 literal for the driver and the URL") {
            val literal = ServerAddress(Host.parse("::1"))
            val address = DriverAddress(listOf(literal), DATABASE)

            address.hosts.single().host shouldBe "[::1]"
            address.url shouldBe "jdbc:postgresql://[::1]:5432/$DATABASE"
        }
    }
})
