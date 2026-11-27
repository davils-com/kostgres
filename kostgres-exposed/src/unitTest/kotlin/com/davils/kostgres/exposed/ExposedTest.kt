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

package com.davils.kostgres.exposed

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.konnect.internetprotocol.network.IpInterface
import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.postgres
import com.davils.kostgres.exposed.paging.Keyset
import com.davils.kostgres.exposed.paging.MAX_PAGE_SIZE
import com.davils.kostgres.exposed.paging.Page
import com.davils.kostgres.exposed.paging.page
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.test.StandardTestDispatcher
import org.jetbrains.exposed.v1.jdbc.selectAll

private const val SECRET: String = "secret"
private const val TOO_LARGE_FETCH: Int = 100_001
private const val TOO_LARGE_BUFFER: Int = 65_537
private const val DEFAULT_FETCH: Int = 1_000
private const val HOST: String = "192.0.2.1"

class ExposedTest : FunSpec({
    context("the description of Exposed") {
        test("refuses a fetch size and a stream buffer outside their rules") {
            val builder = ExposedBuilder()
            builder.fetchSize = TOO_LARGE_FETCH
            builder.streamBuffer = TOO_LARGE_BUFFER

            builder.validate().violations shouldHaveSize 2
            val zero = ExposedBuilder()
            zero.fetchSize = 0
            zero.streamBuffer = 0
            zero.validate().violations shouldHaveSize 2
            shouldThrow<ValidationException> { zero.build() }
        }

        test("keeps every option it was given") {
            val builder = ExposedBuilder()
            builder.fetchSize = 1
            builder.streamBuffer = 1
            builder.isNestedTransactionsEnabled = true
            val configuration = builder.build()

            configuration.fetchSize shouldBe 1
            configuration.streamBuffer shouldBe 1
            configuration.isNestedTransactionsEnabled shouldBe true
            configuration.toString() shouldBe "ExposedConfiguration(fetchSize=1, streamBuffer=1)"
        }
    }

    context("a database for Exposed") {
        test("names its database and releases Exposed on close") {
            val database = postgres(this, StandardTestDispatcher()) {
                applicationName = "unit"
                endpoint { this.database = "orders" }
                tls { isDisabled = true }
                isPlaintextPasswordAllowed = true
                credentials("app", SecretText.of(SECRET))
            }
            try {
                val exposed = database.exposed()
                exposed.toString() shouldBe "ExposedDatabase(${database.configuration.name})"
                exposed.configuration.fetchSize shouldBe DEFAULT_FETCH
                exposed.close()
            } finally {
                database.close()
            }
        }
    }

    context("a table of Kostgres") {
        test("lives in its schema and creates the trigger that keeps updatedAt current") {
            Hosts.tableName shouldBe "network.hosts"
            Plain.tableName shouldBe "plain"
            val trigger = Hosts.updatedAtTrigger()
            trigger shouldHaveSize 2
            trigger[0] shouldContain """create or replace function "network".kostgres_touch_updated_at()"""
            trigger[0] shouldContain "new.updated_at := now()"
            trigger[1] shouldContain "create or replace trigger \"hosts_touch_updated_at\""
            trigger[1] shouldContain """before update on "network"."hosts""""
            Plain.updatedAtTrigger()[1] shouldContain """before update on "plain""""
        }

        test("declares the column types of PostgreSQL") {
            Hosts.address.columnType.sqlType() shouldBe "inet"
            Hosts.gateway.columnType.sqlType() shouldBe "inet"
            Hosts.block.columnType.sqlType() shouldBe "cidr"
            Hosts.name.columnType.sqlType() shouldBe "citext"
            Hosts.path.columnType.sqlType() shouldBe "ltree"
            Hosts.document.columnType.sqlType() shouldBe "tsvector"
            val type = Hosts.address.columnType
            type.parameterMarker(null) shouldBe "?::inet"
            type.valueFromDB(HOST) shouldBe IpAddress.parse(HOST)
            type.notNullValueToDB(IpAddress.parse(HOST)) shouldBe HOST
            Hosts.gateway.columnType.valueFromDB(HOST) shouldBe IpInterface.parse("192.0.2.1/32")
            Hosts.gateway.columnType.valueFromDB("2001:db8::1") shouldBe IpInterface.parse("2001:db8::1/128")
            Hosts.block.columnType.valueFromDB("10.0.0.0/8") shouldBe IpNetwork.parse("10.0.0.0/8")
            Hosts.name.columnType.valueFromDB("Ada") shouldBe "Ada"
            Hosts.name.columnType.nonNullValueToString("O'Brien") shouldBe "'O''Brien'::citext"
            Hosts.name.columnType.notNullValueToDB("Ada") shouldBe "Ada"
        }
    }

    context("paging") {
        test("refuses a page outside its sizes before it runs") {
            shouldThrow<IllegalArgumentException> { Plain.selectAll().page(key = Plain.id, size = 0) { it } }
            shouldThrow<IllegalArgumentException> {
                Plain.selectAll().page(key = Plain.id, size = MAX_PAGE_SIZE + 1) { it }
            }
            shouldThrow<IllegalArgumentException> {
                Plain.selectAll().page(first = Plain.createdAt, second = Plain.id, size = 0) { it }
            }
        }

        test("pages are equal by their items and their next key") {
            val page = Page(items = listOf(1), next = "a")
            page shouldBe Page(items = listOf(1), next = "a")
            page.hashCode() shouldBe Page(items = listOf(1), next = "a").hashCode()
            page shouldNotBe Page(items = listOf(2), next = "a")
            page shouldNotBe Page(items = listOf(1), next = null)
            page.equals(1) shouldBe false
            page.toString() shouldBe "Page(1 items, hasNext=true)"
        }

        test("keysets are equal by their parts") {
            Keyset(1, "a") shouldBe Keyset(1, "a")
            Keyset(1, "a").hashCode() shouldBe Keyset(1, "a").hashCode()
            Keyset(1, "a") shouldNotBe Keyset(1, "b")
            Keyset(1, "a") shouldNotBe Keyset(2, "a")
            Keyset(1, "a").equals("a") shouldBe false
            Keyset(1, "a").toString() shouldBe "Keyset(1, a)"
        }
    }
})
