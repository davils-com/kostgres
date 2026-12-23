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

package com.davils.kostgres.exposed.internal

import java.sql.Connection
import java.sql.ShardingKey

internal class BorrowedConnection(private val borrowed: Connection) : Connection by borrowed {
    override fun commit(): Unit = Unit

    override fun rollback(): Unit = Unit

    override fun close(): Unit = Unit

    override fun isClosed(): Boolean = false

    override fun getAutoCommit(): Boolean = false

    override fun setAutoCommit(autoCommit: Boolean): Unit = Unit

    override fun setReadOnly(readOnly: Boolean): Unit = Unit

    override fun setTransactionIsolation(level: Int): Unit = Unit

    override fun beginRequest(): Unit = borrowed.beginRequest()

    override fun endRequest(): Unit = borrowed.endRequest()

    override fun setShardingKeyIfValid(
        shardingKey: ShardingKey?,
        superShardingKey: ShardingKey?,
        timeout: Int,
    ): Boolean = borrowed.setShardingKeyIfValid(shardingKey, superShardingKey, timeout)

    override fun setShardingKeyIfValid(shardingKey: ShardingKey?, timeout: Int): Boolean =
        borrowed.setShardingKeyIfValid(shardingKey, timeout)

    override fun setShardingKey(shardingKey: ShardingKey?, superShardingKey: ShardingKey?): Unit =
        borrowed.setShardingKey(shardingKey, superShardingKey)

    override fun setShardingKey(shardingKey: ShardingKey?): Unit = borrowed.setShardingKey(shardingKey)
}
