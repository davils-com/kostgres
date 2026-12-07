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

import com.davils.kostgres.exposed.ExposedConfiguration
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.core.vendors.PostgreSQLDialect
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.inTopLevelTransaction
import java.sql.Connection
import java.sql.SQLException

internal fun originalOf(refused: SQLException): SQLException = refused.cause as? SQLException ?: refused

internal class ExposedBridge(configuration: ExposedConfiguration) {
    private val current: ScopedValue<Connection> = ScopedValue.newInstance()

    private val database: Database = Database.connect(
        getNewConnection = { current.get() },
        databaseConfig = DatabaseConfig {
            defaultMaxAttempts = 1
            defaultFetchSize = configuration.fetchSize
            useNestedTransactions = configuration.isNestedTransactionsEnabled
            explicitDialect = PostgreSQLDialect()
        },
    )

    @Suppress("MissingUseCall")
    fun <T> run(connection: Connection, block: JdbcTransaction.() -> T): T {
        val binding = ScopedValue.where(current, BorrowedConnection(connection))
        val attempt: Attempt<T> = binding.call<Attempt<T>, SQLException> {
            inTopLevelTransaction(database) { attempted(block) }
        }
        return when (attempt) {
            is Attempt.Completed -> attempt.value
            is Attempt.Refused -> throw attempt.failure
        }
    }

    fun close() {
        TransactionManager.closeAndUnregister(database)
    }

    private fun <T> JdbcTransaction.attempted(block: JdbcTransaction.() -> T): Attempt<T> = try {
        Attempt.Completed(block())
    } catch (refused: SQLException) {
        Attempt.Refused(originalOf(refused))
    }
}
