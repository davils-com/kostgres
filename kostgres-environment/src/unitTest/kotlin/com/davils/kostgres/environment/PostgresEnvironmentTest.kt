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
import com.davils.knot.environment.environment
import com.davils.konnect.core.port.Port
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.DatabaseConfiguration
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.postgres
import com.davils.kostgres.core.tls.ChannelBinding
import com.davils.kostgres.core.tls.TlsNegotiation
import com.davils.kostgres.testing.pki.TestPki
import com.davils.krypt.tls.TlsContext
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.time.Duration.Companion.seconds

private const val SECRET: String = "s3cret"
private const val PGHOST: String = "PGHOST"
private const val PGDATABASE: String = "PGDATABASE"
private const val ORDERS: String = "orders"
private const val PGPORT: String = "PGPORT"
private const val PGSSLMODE: String = "PGSSLMODE"
private const val FIRST_HOST: String = "db-1"
private const val SECOND_HOST: String = "db-2"
private const val DEFAULT_PORT: Int = 5432
private const val FIRST_PORT: Int = 5433
private const val SECOND_PORT: Int = 5434
private const val SHARED_PORT: Int = 6432
private val REQUIRED: Map<String, String> = mapOf(PGDATABASE to ORDERS, "PGUSER" to "app")

private fun variables(extra: Map<String, String> = emptyMap()): Environment =
    environment { variables(REQUIRED + extra) }

private fun CoroutineScope.configured(
    environment: Environment,
    context: TlsContext? = TestPki.shared.context { applicationProtocols = listOf("postgresql") },
    configure: DatabaseBuilder.() -> Unit = {},
): DatabaseConfiguration {
    val database = postgres(this, StandardTestDispatcher()) {
        applicationName = "unit"
        fromEnvironment(environment, configureTls = { this.context = context })
        isPlaintextPasswordAllowed = true
        configure()
    }
    database.close()
    return database.configuration
}

private fun DatabaseConfiguration.hosts(): List<Pair<String, Port>> =
    endpoint.addresses.map { address -> address.host.toString() to address.port }

class PostgresEnvironmentTest : FunSpec({
    context("the variables of libpq") {
        test("describe the endpoint, the role and TLS with the defaults of libpq") {
            val configuration = configured(variables())

            configuration.hosts() shouldBe listOf("localhost" to Port(DEFAULT_PORT))
            configuration.endpoint.database shouldBe ORDERS
            configuration.tls.isDisabled shouldBe false
            val credentials = configuration.credentials.credentials()
            credentials.shouldBeInstanceOf<Credentials.Certificate>().user shouldBe "app"
        }

        test("take hosts with their ports and every option of TLS they name") {
            val environment = variables(
                mapOf(
                    PGHOST to "db-1,db-2",
                    PGPORT to "$FIRST_PORT,$SECOND_PORT",
                    PGSSLMODE to "verify-full",
                    "PGSSLNEGOTIATION" to "direct",
                    "PGCHANNELBINDING" to "require",
                    "PGAPPNAME" to "billing",
                    "PGCONNECT_TIMEOUT" to "7s",
                ),
            )
            val configuration = configured(environment)

            configuration.hosts() shouldBe listOf(FIRST_HOST to Port(FIRST_PORT), SECOND_HOST to Port(SECOND_PORT))
            configuration.tls.isDisabled shouldBe false
            configuration.tls.negotiation shouldBe TlsNegotiation.Direct
            configuration.tls.channelBinding shouldBe ChannelBinding.Require
            configuration.applicationName shouldBe "billing"
            configuration.connection.connectTimeout shouldBe 7.seconds
        }

        test("turn TLS off and take the password, which still needs to be allowed in plain text") {
            val environment = variables(
                mapOf("PGPASSWORD" to SECRET, PGSSLMODE to "disable", "PGCHANNELBINDING" to "disable"),
            )
            val configuration = configured(environment, context = null)
            val plain = postgres(this, StandardTestDispatcher()) {
                applicationName = "unit"
                fromEnvironment(environment)
                isPlaintextPasswordAllowed = true
            }
            plain.close()

            plain.configuration.tls.isDisabled shouldBe true
            configuration.tls.isDisabled shouldBe true
            val password = configuration.credentials.credentials().shouldBeInstanceOf<Credentials.Password>()
            password.password.reveal { chars -> chars.concatToString() } shouldBe SECRET
            shouldThrow<ValidationException> {
                configured(environment, context = null) { isPlaintextPasswordAllowed = false }
            }
        }

        test("give one port to every host and leave the rest to the code") {
            val environment = variables(mapOf(PGHOST to "db-1,db-2", PGPORT to "$SHARED_PORT"))
            val configuration = configured(environment)

            configuration.hosts() shouldBe listOf(FIRST_HOST to Port(SHARED_PORT), SECOND_HOST to Port(SHARED_PORT))
            configuration.applicationName shouldBe "unit"
        }

        test("refuse a weaker TLS mode, a socket, a bad port and a missing role by the name of the variable") {
            for (mode in listOf("require", "verify-ca", "prefer", "allow")) {
                val refused = shouldThrow<ValidationException> { configured(variables(mapOf(PGSSLMODE to mode))) }
                refused.message shouldContain PGSSLMODE
                refused.message shouldNotContain mode
            }
            shouldThrow<ValidationException> { configured(variables(mapOf(PGHOST to "/var/run/postgresql"))) }
                .message shouldContain PGHOST
            shouldThrow<ValidationException> { configured(variables(mapOf(PGPORT to "70000"))) }
                .message shouldContain PGPORT
            val withoutRole = environment { variable(name = PGDATABASE, value = ORDERS) }
            shouldThrow<ValidationException> { configured(withoutRole) }.message shouldContain "PGUSER"
            shouldThrow<IllegalArgumentException> {
                configured(variables(mapOf(PGHOST to "a,b,c", PGPORT to "1,2")))
            }
        }

        test("never read a variable that points at a file, nor show the password") {
            val names = PostgresEnvironment.describe().map { description -> description.name }
            for (file in listOf("PGPASSFILE", "PGSERVICEFILE", "PGSERVICE", "PGSSLROOTCERT", "PGSSLCERT", "PGSSLKEY")) {
                names.contains(file) shouldBe false
            }
            PostgresEnvironment.describe().toString() shouldNotContain SECRET
            names.toString() shouldContain "PGPASSWORD"
        }
    }
})
