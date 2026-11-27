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

package com.davils.kostgres.core.internal.statement

import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.copy.CopyStatement
import com.davils.kostgres.core.statement.Batch
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.Statement
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import kotlinx.io.asInputStream
import kotlinx.io.asOutputStream
import kotlinx.io.buffered
import org.postgresql.PGConnection
import java.sql.Connection
import java.sql.PreparedStatement

internal object Executions {
    fun execute(connection: Connection, statement: Statement): Long = prepared(connection, statement) { prepared ->
        prepared.execute()
        prepared.largeUpdateCount.coerceAtLeast(0)
    }

    fun <T> query(connection: Connection, statement: Statement, row: (Row) -> T): Collected<T> =
        prepared(connection, statement) { prepared ->
            prepared.executeQuery().use { rows ->
                val mapped = ResultSetRow(rows)
                val values = mutableListOf<T>()
                while (values.size < Limits.MAX_COLLECTED_ROWS && rows.next()) values += row(mapped)
                val isComplete = values.size < Limits.MAX_COLLECTED_ROWS || !rows.next()
                Collected(values, isComplete)
            }
        }

    fun <T : Any> single(connection: Connection, statement: Statement, row: (Row) -> T): T? =
        prepared(connection, statement) { prepared ->
            prepared.maxRows = 1
            prepared.executeQuery().use { rows ->
                val first = rows.takeIf { found -> found.next() }
                first?.let { found -> row(ResultSetRow(found)) }
            }
        }

    fun batch(connection: Connection, batch: Batch): List<Long> =
        connection.prepareStatement(batch.compiled).use { prepared ->
            batch.rows.forEach { row ->
                bind(prepared, row)
                prepared.addBatch()
            }
            val counts = prepared.executeLargeBatch()
            counts.map { count -> count.coerceAtLeast(0) }
        }

    @Suppress("MissingUseCall")
    fun open(connection: Connection, statement: Statement, fetchSize: Int): Cursor {
        val prepared = connection.prepareStatement(statement.compiled)
        var isOpened = false
        try {
            bind(prepared, statement.bindings)
            prepared.fetchSize = fetchSize
            val cursor = Cursor(prepared, prepared.executeQuery())
            isOpened = true
            return cursor
        } finally {
            if (!isOpened) prepared.close()
        }
    }

    @Suppress("MissingUseCall")
    fun copyIn(connection: Connection, statement: CopyStatement, source: RawSource): Long {
        val copy = connection.unwrap(PGConnection::class.java).copyAPI
        val input = source.buffered()
        return copy.copyIn(statement.into, input.asInputStream())
    }

    @Suppress("MissingUseCall")
    fun copyOut(connection: Connection, statement: CopyStatement, sink: RawSink): Long {
        val copy = connection.unwrap(PGConnection::class.java).copyAPI
        val output = sink.buffered()
        val stream = output.asOutputStream()
        val rows = copy.copyOut(statement.out, stream)
        stream.flush()
        output.flush()
        return rows
    }

    private inline fun <T> prepared(
        connection: Connection,
        statement: Statement,
        action: (PreparedStatement) -> T,
    ): T = connection.prepareStatement(statement.compiled).use { prepared ->
        bind(prepared, statement.bindings)
        action(prepared)
    }

    private fun bind(prepared: PreparedStatement, bindings: List<Bound<*>>) {
        bindings.forEachIndexed { index, bound -> bound.bind(prepared, index + 1) }
    }
}
