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

import com.davils.konnect.core.port.Port
import com.davils.kore.core.size.DataSize
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.fixture.DATABASE
import com.davils.kostgres.core.fixture.TlsContexts
import com.davils.kostgres.core.fixture.USER
import com.davils.kostgres.core.fixture.configured
import com.davils.kostgres.core.tenancy.TenancyMode
import com.davils.kostgres.core.tls.TlsNegotiation
import com.davils.kostgres.testing.pki.TestPki
import com.davils.krypt.core.SecretText
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.tls
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val REPLICA: String = "replica.internal"
private const val LARGE_POOL: Int = 65

private fun violations(tls: Boolean = true, configure: DatabaseBuilder.() -> Unit): List<String> {
    val builder = DatabaseBuilder()
    builder.applicationName = "unit"
    builder.endpoint { database = DATABASE }
    if (tls) builder.tls { context = TlsContexts.client }
    builder.credentials(USER, SecretText.of("secret"))
    builder.configure()
    val report = builder.validate()
    return (report.errors + report.warnings).map { violation -> violation.code.value }
}

private fun serverContext(): TlsContext {
    val pki = TestPki.shared
    val configuration = tls(TlsRole.Server, Crypto()) {
        trust { anchors = listOf(pki.anchor) }
        identities = listOf(pki.client(USER))
    }
    return TlsContext(configuration)
}

class ConfigurationRulesTest : FunSpec({
    context("tenancy") {
        test("refuses a setting that is not two identifiers and a prefix that starts none") {
            listOf("tenant", "a.b.c", "App.tenant").forEach { setting ->
                violations { tenancy { this.setting = setting } } shouldContain ViolationCodes.INVALID_NAME.value
            }
            violations { tenancy { schemaPrefix = "1tenant_" } } shouldContain ViolationCodes.INVALID_NAME.value
            violations { tenancy { schemaPrefix = "pg_tenant_" } } shouldContain ViolationCodes.INVALID_NAME.value
            val schema = configured { tenancy { mode = TenancyMode.Schema } }.tenancy
            schema.isEnabled shouldBe true
            schema.toString() shouldContain "mode=Schema"
            configured().tenancy.isEnabled shouldBe false
        }
    }

    context("replicas") {
        test("refuse a bad host, port 0, a replica named twice and too many replicas") {
            violations { replicas { replica("-bad") } } shouldContain ViolationCodes.INVALID_HOST.value
            violations { replicas { replica(REPLICA, Port(0)) } } shouldContain ViolationCodes.INVALID_HOST.value
            violations {
                replicas {
                    replica(REPLICA)
                    replica(REPLICA)
                }
            } shouldContain ViolationCodes.INVALID_HOST.value
            violations {
                replicas { repeat(Limits.MAX_REPLICAS + 1) { index -> replica("replica-$index.internal") } }
            } shouldContain ViolationCodes.INVALID_HOST.value
        }

        test("refuse an endless or negative catch-up and a lag of zero") {
            listOf(Duration.INFINITE, (-1).seconds).forEach { timeout ->
                violations { replicas { catchUpTimeout = timeout } } shouldContain ViolationCodes.INVALID_DURATION.value
            }
            violations { replicas { maxLag = DataSize.ZERO } } shouldContain ViolationCodes.INVALID_SIZE.value
            configured { replicas { replica(REPLICA) } }.replicas.toString() shouldContain REPLICA
        }
    }

    context("TLS") {
        test("refuses a context that neither verifies the host nor pins the key, and warns about TLS 1.2") {
            val pki = TestPki.shared
            val unverified = pki.context { isHostnameVerified = false }
            val pinned = TlsContexts.pinned
            val legacy = pki.context { isTls12Enabled = true }

            violations(tls = false) { tls { context = unverified } } shouldContain ViolationCodes.TLS_UNVERIFIED.value
            violations(tls = false) { tls { context = pinned } } shouldBe emptyList()
            violations(tls = false) { tls { context = legacy } } shouldBe listOf(ViolationCodes.TLS_LEGACY.value)
        }

        test("needs a client context with the protocol its negotiation needs") {
            violations(tls = false) { tls {} } shouldContain ViolationCodes.TLS_REQUIRED.value
            val server = serverContext()
            violations(tls = false) { tls { context = server } } shouldContain ViolationCodes.TLS_MISMATCH.value
            violations(tls = false) {
                tls {
                    context = TlsContexts.client
                    negotiation = TlsNegotiation.Direct
                }
            } shouldContain ViolationCodes.TLS_MISMATCH.value
            violations(tls = false) {
                tls {
                    context = TlsContexts.direct
                    negotiation = TlsNegotiation.Direct
                }
            } shouldBe emptyList()
        }
    }

    context("the pool") {
        test("warns about a pool larger than PostgreSQL serves well and shows its options") {
            violations { pool { maxSize = LARGE_POOL } } shouldContain ViolationCodes.LARGE_POOL.value
            configured { pool { minIdle = 1 } }.pool.toString() shouldContain "minIdle=1"
            configured().pool.toString() shouldContain "minIdle="
        }
    }

    context("the name of a database") {
        test("may start with a digit and hold dashes, but no underscore") {
            violations { name = "9-orders" } shouldBe emptyList()
            violations { name = "orders_1" } shouldContain ViolationCodes.INVALID_NAME.value
            shouldThrow<ValidationException> { DatabaseBuilder().build() }
        }
    }
})
