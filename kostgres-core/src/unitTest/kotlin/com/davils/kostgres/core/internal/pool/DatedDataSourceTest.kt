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

package com.davils.kostgres.core.internal.pool

import com.davils.kostgres.core.fixture.proxyOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.sql.Connection
import java.sql.ConnectionBuilder
import java.sql.ShardingKeyBuilder
import javax.sql.DataSource

private const val SHARDING: String = "setShardingKey"

class DatedDataSourceTest : FunSpec({
    context("a source that dates its connections") {
        test("passes the optional calls of JDBC on") {
            val calls = mutableListOf<String>()
            val handled = listOf("beginRequest", "endRequest", SHARDING).associateWith { name ->
                { _: List<Any?> ->
                    calls += name
                    null
                }
            }
            val opened = proxyOf(
                Connection::class.java,
                handled + ("setShardingKeyIfValid" to { arguments -> arguments.size == 2 }),
            )
            val connections = proxyOf(ConnectionBuilder::class.java, emptyMap())
            val keys = proxyOf(ShardingKeyBuilder::class.java, emptyMap())
            val source = DatedDataSource(
                proxyOf(
                    DataSource::class.java,
                    mapOf(
                        "getConnection" to { _ -> opened },
                        "createConnectionBuilder" to { _ -> connections },
                        "createShardingKeyBuilder" to { _ -> keys },
                    ),
                ),
            )

            source.connection.use { connection ->
                connection.beginRequest()
                connection.endRequest()
                connection.setShardingKey(null)
                connection.setShardingKey(null, null)
                connection.setShardingKeyIfValid(null, 1) shouldBe true
                connection.setShardingKeyIfValid(null, null, 1) shouldBe false
            }

            calls shouldContainExactly listOf("beginRequest", "endRequest", SHARDING, SHARDING)
            (source.createConnectionBuilder() === connections) shouldBe true
            (source.createShardingKeyBuilder() === keys) shouldBe true
        }
    }
})
