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

package com.davils.kostgres.core.internal.session

import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.driver.JdbcFailures
import org.postgresql.PGConnection
import java.io.IOException
import java.sql.Connection
import java.sql.SQLException
import java.util.concurrent.Executor

internal class JdbcSession(private val connection: Connection, private val evict: (Connection) -> Unit) : SessionApi {
    override fun begin(begin: SessionBegin): DriverOutcome<Unit> = attempt {
        connection.autoCommit = false
        connection.prepareStatement(begin.sql).use { statement ->
            begin.parameters.forEachIndexed { index, value -> statement.setString(index + 1, value) }
            statement.execute()
        }
    }

    override fun settings(settings: Map<String, String>): DriverOutcome<Unit> = attempt {
        if (settings.isNotEmpty()) applied(settings)
    }

    private fun applied(settings: Map<String, String>) {
        val sql = "select " + settings.keys.joinToString { SETTING }
        connection.prepareStatement(sql).use { statement ->
            val values = settings.flatMap { (name, value) -> listOf(name, value) }
            values.forEachIndexed { index, value -> statement.setString(index + 1, value) }
            statement.execute()
        }
    }

    override fun <T> run(block: (Connection) -> T): DriverOutcome<T> = attempt { block(connection) }

    override fun commit(): DriverOutcome<Unit> = attempt {
        connection.commit()
        connection.autoCommit = true
    }

    override fun rollback(): DriverOutcome<Unit> = attempt {
        connection.rollback()
        connection.autoCommit = true
    }

    override fun cancel() {
        attempt { connection.unwrap(PGConnection::class.java).cancelQuery() }
    }

    override fun abort() {
        attempt { connection.abort(DIRECT) }
    }

    override fun discard() {
        evict(connection)
    }

    override fun close() {
        attempt { connection.close() }
    }

    private inline fun <T> attempt(action: () -> T): DriverOutcome<T> = try {
        DriverOutcome.Done(action())
    } catch (refused: SQLException) {
        DriverOutcome.Failed(JdbcFailures.of(refused))
    } catch (broken: IOException) {
        DriverOutcome.Failed(DriverFailure.Broken(broken.message))
    }

    private companion object {
        private const val SETTING: String = "pg_catalog.set_config(?, ?, true)"
        private val DIRECT: Executor = Executor { command -> command.run() }
    }
}
