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

package com.davils.kostgres.core.internal.driver

import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.fixture.configured
import com.davils.kostgres.core.fixture.plaintext
import com.davils.kostgres.core.internal.tls.SealedSocketFactory
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldContainAll
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe

private const val OFF: String = "false"
private const val REQUIRE_AUTH: String = "requireAuth"
private const val SSL_MODE: String = "sslmode"
private const val SSL_FACTORY: String = "sslfactory"

private val FILE_PROPERTIES: List<String> = listOf(
    "sslrootcert",
    "sslcert",
    "sslkey",
    "sslpassword",
    "sslpasswordcallback",
    "service",
    "socketFactory",
    "authenticationPluginClassName",
    "sslhostnameverifier",
    "connectExecutor",
    "hostRecheckSeconds",
)

class DriverPropertiesTest : FunSpec({
    context("the hardened properties") {
        test(
            "pin the server version, refuse Kerberos, never autosave and leave the choice of the primary to Kostgres",
        ) {
            val properties = DriverProperties.of(configured())

            properties shouldContainAll mapOf(
                "assumeMinServerVersion" to "18",
                "gssEncMode" to "disable",
                "jaasLogin" to OFF,
                "autosave" to "never",
                "loadBalanceHosts" to OFF,
                "targetServerType" to "any",
            )
        }

        test("set no property through which the driver would load a class or read a file") {
            val properties = DriverProperties.of(configured())

            FILE_PROPERTIES.forEach { name -> properties shouldNotContainKey name }
        }

        test("hide the detail of server errors unless the diagnostics are on") {
            val hidden = DriverProperties.of(configured())
            val shown = DriverProperties.of(configured { telemetry { isDiagnosticsEnabled = true } })

            hidden["logServerErrorDetail"] shouldBe OFF
            shown["logServerErrorDetail"] shouldBe "true"
        }
    }

    context("the transport") {
        test("hands every TLS connection to the sealed socket factory") {
            val properties = DriverProperties.of(configured())

            properties[SSL_FACTORY] shouldBe SealedSocketFactory::class.java.name
            properties[SSL_MODE] shouldBe "verify-full"
        }

        test("switches TLS off only when the configuration does") {
            val properties = DriverProperties.of(plaintext())

            properties[SSL_MODE] shouldBe "disable"
            properties shouldNotContainKey SSL_FACTORY
        }
    }

    context("the authentication") {
        test("requires SCRAM for a password and nothing else for a client certificate") {
            DriverProperties.authenticated(user = "app", password = "secret")[REQUIRE_AUTH] shouldBe "scram-sha-256"
            DriverProperties.authenticated(user = "app", password = null)[REQUIRE_AUTH] shouldBe "none"
        }

        test("always sends a password, so the driver never looks one up") {
            DriverProperties.authenticated(user = "app", password = null)["password"] shouldBe ""
        }
    }

    context("the transaction pooler profile") {
        test("prepares and caches no statement on the server") {
            val pooled = configured {
                profile = Profile.TransactionPooler
                connection { prepareThreshold = 0 }
            }

            val properties = DriverProperties.of(pooled)

            properties["preparedStatementCacheQueries"] shouldBe "0"
            properties["prepareThreshold"] shouldBe "0"
        }
    }
})
