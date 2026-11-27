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
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.endpoint.Host
import com.davils.kostgres.core.fixture.DATABASE
import com.davils.kostgres.core.fixture.TlsContexts
import com.davils.kostgres.core.fixture.USER
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TOO_LONG: Int = 64
private const val REFUSED_HOSTS: Int = 3
private const val PREVIEW: Int = 16

private fun refusing(text: String): String = "refuses '${text.take(PREVIEW)}'"

private fun codesOf(configure: DatabaseBuilder.() -> Unit): List<String> {
    val builder = DatabaseBuilder()
    builder.applicationName = "unit"
    builder.tls { context = TlsContexts.client }
    builder.credentials(USER, SecretText.of("secret"))
    builder.configure()
    val refused = runCatching { builder.build() }.exceptionOrNull() as? ValidationException ?: return emptyList()
    return refused.report.violations.map { violation -> violation.code.value }
}

private val badNames: List<String> = listOf("", "Upper", "-start", "space name", "a".repeat(TOO_LONG + 1))
private val badDatabases: List<String> = listOf("", "-start", "semi;colon", "a".repeat(TOO_LONG))
private val badHosts: List<String> = listOf("", "-host", "host-", "under_score", "a".repeat(TOO_LONG) + ".example")
private val badApplications: List<String> = listOf("", " leading", "tab\tname", "caf\u00e9", "a".repeat(TOO_LONG))

class RulesTest : FunSpec({
    context("the name of a database") {
        withTests(nameFn = ::refusing, ts = badNames) { name ->
            codesOf {
                this.name = name
                endpoint { database = DATABASE }
            } shouldContain ViolationCodes.INVALID_NAME.value
        }

        test("accepts lower-case letters, digits and hyphens") {
            codesOf {
                name = "orders-2"
                endpoint { database = DATABASE }
            } shouldBe emptyList()
        }
    }

    context("the application name") {
        withTests(nameFn = ::refusing, ts = badApplications) { name ->
            codesOf {
                applicationName = name
                endpoint { database = DATABASE }
            } shouldContain ViolationCodes.INVALID_NAME.value
        }
    }

    context("the name of the database on the server") {
        withTests(nameFn = ::refusing, ts = badDatabases) { name ->
            codesOf { endpoint { database = name } } shouldContain ViolationCodes.INVALID_DATABASE.value
        }

        test("accepts letters, digits, underscores, dots and hyphens") {
            codesOf { endpoint { database = "Orders_2.prod-1" } } shouldBe emptyList()
        }
    }

    context("a host") {
        withTests(nameFn = ::refusing, ts = badHosts) { host ->
            Host.parseOrNull(host) shouldBe null
            codesOf {
                endpoint {
                    this.host = host
                    database = DATABASE
                }
            } shouldContain ViolationCodes.INVALID_HOST.value
        }

        test("accepts names, IPv4 and IPv6 literals and keeps names in lower case") {
            Host.parseOrNull("DB-1.Example") shouldNotBe null
            Host.parse("DB-1.Example").authority shouldBe "db-1.example"
            Host.parse("10.0.0.1").authority shouldBe "10.0.0.1"
            Host.parse("::1").authority shouldBe "[::1]"
            shouldThrow<IllegalArgumentException> { Host.parse("bad host") }
        }

        test("refuses port 0, a host named twice and too many hosts") {
            val codes = codesOf {
                endpoint {
                    database = DATABASE
                    failover("localhost")
                    failover("bad host")
                    repeat(Limits.MAX_HOSTS) { index -> failover("host-$index") }
                }
            }
            val zero = codesOf {
                endpoint {
                    port = Port.MIN
                    database = DATABASE
                }
            }

            codes.count { code -> code == ViolationCodes.INVALID_HOST.value } shouldBe REFUSED_HOSTS
            zero shouldContain ViolationCodes.INVALID_HOST.value
        }

        test("rechecks hosts only after whole seconds") {
            codesOf {
                endpoint {
                    database = DATABASE
                    hostRecheck = 1500.milliseconds
                }
            } shouldContain ViolationCodes.INVALID_DURATION.value
        }
    }

    context("a duration") {
        withTests(
            nameFn = { duration -> "is refused when it is $duration" },
            ts = listOf(Duration.ZERO, (-1).seconds, Duration.INFINITE),
        ) { duration ->
            codesOf {
                endpoint { database = DATABASE }
                credentialsRefresh = duration
            } shouldContain ViolationCodes.INVALID_DURATION.value
        }

        test("is refused below the least a pool accepts") {
            codesOf {
                endpoint { database = DATABASE }
                pool {
                    borrowTimeout = 1.milliseconds
                    maxLifetime = Duration.INFINITE
                    minIdle = Limits.MAX_POOL_SIZE + 1
                }
            }.count { code -> code == ViolationCodes.INVALID_DURATION.value } shouldBe 2
        }
    }

    context("a timeout of the driver") {
        withTests(
            nameFn = { duration -> "is refused in whole seconds when it is $duration" },
            ts = listOf(Duration.ZERO, 1500.milliseconds, Duration.INFINITE),
        ) { duration ->
            codesOf {
                endpoint { database = DATABASE }
                connection { connectTimeout = duration }
            } shouldContain ViolationCodes.INVALID_DURATION.value
        }
    }
})
