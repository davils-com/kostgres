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

package com.davils.kostgres.core

import com.davils.kollect.core.meterRegistry
import com.davils.konnect.core.port.Port
import com.davils.kontinuity.bulkhead.bulkheadConfig
import com.davils.kontinuity.circuitbreaker.circuitBreakerConfig
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.size.mebibytes
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.fixture.DATABASE
import com.davils.kostgres.core.fixture.TlsContexts
import com.davils.kostgres.core.fixture.USER
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.tenancy.TenancyMode
import com.davils.kostgres.core.tenancy.TenantResolver
import com.davils.kostgres.core.tls.ChannelBinding
import com.davils.kostgres.core.tls.TlsNegotiation
import com.davils.kostgres.core.transaction.Isolation
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SECRET: String = "never-shown"
private const val POOLER_PORT: Int = 6432
private const val PREPARE_THRESHOLD: Int = 3
private const val CACHE_SIZE: Int = 64
private const val RESULT_BUFFER: Int = 16
private const val FETCH_SIZE: Int = 500
private const val POOL_SIZE: Int = 20
private const val ATTEMPTS: Int = 5

private fun DatabaseBuilder.minimal() {
    applicationName = "unit"
    endpoint { database = DATABASE }
    tls { context = TlsContexts.client }
    credentials(USER, SecretText.of(SECRET))
}

private fun refusalsOf(configure: DatabaseBuilder.() -> Unit): List<Pair<String, String>> {
    val builder = DatabaseBuilder()
    builder.configure()
    val refused = shouldThrow<ValidationException> { builder.build() }
    return refused.report.violations.map { violation -> violation.path.toString() to violation.code.value }
}

class ConfigurationTest : FunSpec({
    context("a complete description") {
        test("keeps every option it was given") {
            val registry = meterRegistry()
            val builder = DatabaseBuilder()
            builder.applicationName = "unit"
            builder.credentials(USER, SecretText.of(SECRET))
            builder.name = "orders"
            builder.credentialsRefresh = 2.minutes
            builder.endpoint {
                host = "db.internal"
                port = Port(POOLER_PORT)
                database = DATABASE
                schema = Identifier("app")
                hostRecheck = 30.seconds
                failover("db-2.internal")
            }
            builder.connection {
                connectTimeout = 3.seconds
                loginTimeout = 4.seconds
                socketTimeout = 60.seconds
                cancelTimeout = 2.seconds
                isKeepAlive = false
                isTcpNoDelay = false
                prepareThreshold = PREPARE_THRESHOLD
                statementCacheSize = CACHE_SIZE
                isBatchRewritten = false
                maxResultBuffer = RESULT_BUFFER.mebibytes
                fetchSize = FETCH_SIZE
            }
            builder.pool {
                maxSize = POOL_SIZE
                minIdle = 2
                borrowTimeout = 3.seconds
                validationTimeout = 1.seconds
                maxLifetime = 20.minutes
                idleTimeout = 5.minutes
                keepalive = 2.minutes
                leakDetection = 30.seconds
            }
            builder.transactions {
                isolation = Isolation.RepeatableRead
                lockTimeout = 2.seconds
                statementTimeout = 20.seconds
                idleTimeout = 30.seconds
                timeout = 2.minutes
            }
            builder.replicas {
                replica("replica-1.internal")
                preference = ReadPreference.ReplicaPreferred
                maxLag = 1.mebibytes
                maxDelay = 2.seconds
                checkInterval = 500.milliseconds
                catchUpTimeout = 1.seconds
                isPositionTracked = true
            }
            builder.resilience {
                attempts = ATTEMPTS
                backoff = fixed(100.milliseconds)
                circuitBreaker = circuitBreakerConfig {}
                bulkhead = bulkheadConfig {}
            }
            builder.tenancy {
                mode = TenancyMode.Schema
                setting = "app.tenant"
                schemaPrefix = "tenant_"
                sharedSchemas = listOf(Identifier("shared"))
                resolver = TenantResolver { "acme" }
            }
            builder.telemetry {
                meters = registry
                isStatementTraced = true
                slowTransaction = 2.seconds
                isDiagnosticsEnabled = true
            }
            builder.tls {
                context = TlsContexts.direct
                channelBinding = ChannelBinding.Require
                negotiation = TlsNegotiation.Direct
            }

            val built = runCatching { builder.build() }
            val configuration = built.getOrElse(::refusedWith)

            configuration.name shouldBe "orders"
            configuration.credentialsRefresh shouldBe 2.minutes
            configuration.endpoint.addresses.size shouldBe 2
            configuration.endpoint.schema shouldBe Identifier("app")
            configuration.endpoint.hostRecheck shouldBe 30.seconds
            configuration.connection.fetchSize shouldBe FETCH_SIZE
            configuration.connection.maxResultBuffer shouldBe RESULT_BUFFER.mebibytes
            configuration.connection.isKeepAlive shouldBe false
            configuration.pool.maxSize shouldBe POOL_SIZE
            configuration.pool.idle shouldBe 2
            configuration.pool.leakDetection shouldBe 30.seconds
            configuration.transactions.isolation shouldBe Isolation.RepeatableRead
            configuration.transactions.timeout shouldBe 2.minutes
            configuration.replicas.addresses.size shouldBe 1
            configuration.replicas.preference shouldBe ReadPreference.ReplicaPreferred
            configuration.replicas.isPositionTracked shouldBe true
            configuration.resilience.attempts shouldBe ATTEMPTS
            configuration.tenancy.mode shouldBe TenancyMode.Schema
            configuration.telemetry.isStatementTraced shouldBe true
            configuration.tls.channelBinding shouldBe ChannelBinding.Require
            configuration.toString() shouldNotContain SECRET
        }
    }

    context("an incomplete description") {
        test("reports the missing endpoint, credentials and TLS together") {
            val refusals = refusalsOf { applicationName = "unit" }

            refusals.map { (path, _) -> path } shouldContainAll listOf("endpoint", "credentials", "tls")
        }
    }

    context("an invalid description") {
        test("reports every problem under the path of its option") {
            val refusals = refusalsOf {
                minimal()
                name = "Not A Name"
                endpoint { database = "" }
                connection {
                    fetchSize = 0
                    loginTimeout = 1.milliseconds
                }
                pool {
                    maxSize = 0
                    borrowTimeout = 1.milliseconds
                }
                transactions {
                    lockTimeout = 30.seconds
                    statementTimeout = 10.seconds
                }
                replicas { checkInterval = 1.milliseconds }
            }
            val codes = refusals.map { (_, code) -> code }

            codes shouldContain ViolationCodes.INVALID_NAME.value
            codes shouldContain ViolationCodes.TIMEOUT_ORDER.value
        }

        test("refuses a password over a connection without TLS unless it is allowed") {
            val refusals = refusalsOf {
                applicationName = "unit"
                endpoint { database = DATABASE }
                tls { isDisabled = true }
                credentials = CredentialsProvider.of(USER, SecretText.of(SECRET))
            }

            refusals.map { (_, code) -> code } shouldContain ViolationCodes.PLAINTEXT_PASSWORD.value
        }

        test("refuses a context or a required channel binding while TLS is switched off") {
            val refusals = refusalsOf {
                applicationName = "unit"
                endpoint { database = DATABASE }
                tls {
                    isDisabled = true
                    context = TlsContexts.client
                    channelBinding = ChannelBinding.Require
                }
                credentials(USER, SecretText.of(SECRET))
            }

            refusals shouldContainAll listOf(
                "tls.context" to ViolationCodes.TLS_MISMATCH.value,
                "tls.channelBinding" to ViolationCodes.TLS_MISMATCH.value,
            )
        }
    }

    context("a built description") {
        test("can no longer be changed") {
            val builder = DatabaseBuilder()
            builder.minimal()
            builder.build()

            shouldThrow<IllegalStateException> { builder.name = "late" }
        }
    }

    context("the codes of violations") {
        test("keep their stable values") {
            ViolationCodes.INVALID_HOST.value shouldBe "kostgres.invalid-host"
            ViolationCodes.PROFILE_CONFLICT.value shouldBe "kostgres.profile-conflict"
            ViolationCodes.LARGE_POOL.value shouldBe "kostgres.large-pool"
        }
    }
})

private fun refusedWith(failure: Throwable): Nothing {
    val refused = failure as? ValidationException ?: throw failure
    error(refused.report.toString())
}
