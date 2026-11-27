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

package com.davils.kostgres.core.statement

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import java.math.BigDecimal
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid
import java.sql.Array as JdbcArray
import java.time.LocalDate as JavaLocalDate
import java.time.LocalDateTime as JavaLocalDateTime
import java.util.UUID as JavaUuid
import kotlin.uuid.Uuid as KotlinUuid

/**
 * A type of PostgreSQL that a parameter is bound as and a column is read as, with the Kotlin type it maps to.
 *
 * The type decides how a value travels, so a value never reaches SQL as text that was put together. Its type
 * parameter is the Kotlin type of a value.
 *
 * @since 1.0.0
 */
public sealed class SqlType<T : Any>(
    /**
     * The name of the type in SQL, such as `bigint`.
     *
     * @since 1.0.0
     */
    public val sqlName: String,
    private val jdbcType: Int,
) {
    internal abstract fun write(statement: PreparedStatement, index: Int, value: T)

    internal abstract fun read(rows: ResultSet, column: String): T?

    internal fun bind(statement: PreparedStatement, index: Int, value: T?) {
        if (value == null) return statement.setNull(index, jdbcType)
        write(statement, index, value)
    }

    override fun toString(): String = sqlName

    /**
     * A text, `text` or `varchar`.
     *
     * @since 1.0.0
     */
    public object Text : SqlType<String>("text", Types.VARCHAR) {
        override fun write(statement: PreparedStatement, index: Int, value: String) {
            statement.setString(index, value)
        }

        override fun read(rows: ResultSet, column: String): String? = rows.getString(column)
    }

    /**
     * A 32-bit integer, `integer`.
     *
     * @since 1.0.0
     */
    public object Int4 : SqlType<Int>("integer", Types.INTEGER) {
        override fun write(statement: PreparedStatement, index: Int, value: Int) {
            statement.setInt(index, value)
        }

        override fun read(rows: ResultSet, column: String): Int? {
            val value = rows.getInt(column)
            return value.takeUnless { rows.wasNull() }
        }
    }

    /**
     * A 64-bit integer, `bigint`.
     *
     * @since 1.0.0
     */
    public object Int8 : SqlType<Long>("bigint", Types.BIGINT) {
        override fun write(statement: PreparedStatement, index: Int, value: Long) {
            statement.setLong(index, value)
        }

        override fun read(rows: ResultSet, column: String): Long? {
            val value = rows.getLong(column)
            return value.takeUnless { rows.wasNull() }
        }
    }

    /**
     * A double precision floating point number, `double precision`.
     *
     * @since 1.0.0
     */
    public object Float8 : SqlType<Double>("double precision", Types.DOUBLE) {
        override fun write(statement: PreparedStatement, index: Int, value: Double) {
            statement.setDouble(index, value)
        }

        override fun read(rows: ResultSet, column: String): Double? {
            val value = rows.getDouble(column)
            return value.takeUnless { rows.wasNull() }
        }
    }

    /**
     * An exact decimal number, `numeric`.
     *
     * @since 1.0.0
     */
    public object Numeric : SqlType<BigDecimal>("numeric", Types.NUMERIC) {
        override fun write(statement: PreparedStatement, index: Int, value: BigDecimal) {
            statement.setBigDecimal(index, value)
        }

        override fun read(rows: ResultSet, column: String): BigDecimal? = rows.getBigDecimal(column)
    }

    /**
     * A truth value, `boolean`.
     *
     * @since 1.0.0
     */
    public object Bool : SqlType<Boolean>("boolean", Types.BOOLEAN) {
        override fun write(statement: PreparedStatement, index: Int, value: Boolean) {
            statement.setBoolean(index, value)
        }

        override fun read(rows: ResultSet, column: String): Boolean? {
            val isTrue = rows.getBoolean(column)
            return isTrue.takeUnless { rows.wasNull() }
        }
    }

    /**
     * Bytes, `bytea`; the array is copied in neither direction, so it must not change while a statement uses it.
     *
     * @since 1.0.0
     */
    public object Bytea : SqlType<ByteArray>("bytea", Types.BINARY) {
        override fun write(statement: PreparedStatement, index: Int, value: ByteArray) {
            statement.setBytes(index, value)
        }

        override fun read(rows: ResultSet, column: String): ByteArray? = rows.getBytes(column)
    }

    /**
     * A UUID, `uuid`.
     *
     * @since 1.0.0
     */
    public object Uuid : SqlType<KotlinUuid>("uuid", Types.OTHER) {
        override fun write(statement: PreparedStatement, index: Int, value: KotlinUuid) {
            statement.setObject(index, value.toJavaUuid())
        }

        override fun read(rows: ResultSet, column: String): KotlinUuid? {
            val value = rows.getObject(column, JavaUuid::class.java)
            return value?.toKotlinUuid()
        }
    }

    /**
     * An instant, `timestamp with time zone`, always written and read in UTC.
     *
     * @since 1.0.0
     */
    public object Timestamptz : SqlType<Instant>("timestamp with time zone", Types.TIMESTAMP_WITH_TIMEZONE) {
        override fun write(statement: PreparedStatement, index: Int, value: Instant) {
            val instant = value.toJavaInstant()
            statement.setObject(index, instant.atOffset(ZoneOffset.UTC))
        }

        override fun read(rows: ResultSet, column: String): Instant? {
            val value = rows.getObject(column, OffsetDateTime::class.java) ?: return null
            val instant = value.toInstant()
            return instant.toKotlinInstant()
        }
    }

    /**
     * A calendar date, `date`.
     *
     * @since 1.0.0
     */
    public object Date : SqlType<LocalDate>("date", Types.DATE) {
        override fun write(statement: PreparedStatement, index: Int, value: LocalDate) {
            statement.setObject(index, value.toJavaLocalDate())
        }

        override fun read(rows: ResultSet, column: String): LocalDate? {
            val value = rows.getObject(column, JavaLocalDate::class.java)
            return value?.toKotlinLocalDate()
        }
    }

    /**
     * A date and a time without a time zone, `timestamp`.
     *
     * @since 1.0.0
     */
    public object Timestamp : SqlType<LocalDateTime>("timestamp", Types.TIMESTAMP) {
        override fun write(statement: PreparedStatement, index: Int, value: LocalDateTime) {
            statement.setObject(index, value.toJavaLocalDateTime())
        }

        override fun read(rows: ResultSet, column: String): LocalDateTime? {
            val value = rows.getObject(column, JavaLocalDateTime::class.java)
            return value?.toKotlinLocalDateTime()
        }
    }

    /**
     * A JSON document as its text, `jsonb`; the server parses and checks it.
     *
     * @since 1.0.0
     */
    public object Jsonb : SqlType<String>("jsonb", Types.OTHER) {
        override fun write(statement: PreparedStatement, index: Int, value: String) {
            statement.setObject(index, value, Types.OTHER)
        }

        override fun read(rows: ResultSet, column: String): String? = rows.getString(column)
    }

    /**
     * An array of texts, `text[]`; an element must not be null.
     *
     * @since 1.0.0
     */
    public object TextArray : SqlType<List<String>>("text[]", Types.ARRAY) {
        override fun write(statement: PreparedStatement, index: Int, value: List<String>) {
            statement.setArray(index, statement.connection.createArrayOf("text", value.toTypedArray()))
        }

        override fun read(rows: ResultSet, column: String): List<String>? {
            val array = rows.getArray(column) ?: return null
            return elementsOf<String>(array)
        }
    }

    /**
     * An array of 64-bit integers, `bigint[]`; an element must not be null.
     *
     * @since 1.0.0
     */
    public object Int8Array : SqlType<List<Long>>("bigint[]", Types.ARRAY) {
        override fun write(statement: PreparedStatement, index: Int, value: List<Long>) {
            statement.setArray(index, statement.connection.createArrayOf("bigint", value.toTypedArray()))
        }

        override fun read(rows: ResultSet, column: String): List<Long>? {
            val array = rows.getArray(column) ?: return null
            return elementsOf<Long>(array)
        }
    }

    /**
     * An array of UUIDs, `uuid[]`; an element must not be null.
     *
     * @since 1.0.0
     */
    public object UuidArray : SqlType<List<KotlinUuid>>("uuid[]", Types.ARRAY) {
        override fun write(statement: PreparedStatement, index: Int, value: List<KotlinUuid>) {
            val elements = value.map { uuid -> uuid.toJavaUuid() }
            statement.setArray(index, statement.connection.createArrayOf("uuid", elements.toTypedArray()))
        }

        override fun read(rows: ResultSet, column: String): List<KotlinUuid>? {
            val array = rows.getArray(column) ?: return null
            val elements = elementsOf<JavaUuid>(array)
            return elements.map { uuid -> uuid.toKotlinUuid() }
        }
    }
}

private const val NULL_ELEMENT: String = "The array holds NULL, which a list of non-null values cannot hold"

private inline fun <reified E : Any> elementsOf(array: JdbcArray): List<E> {
    val elements = array.array as Array<*>
    return elements.map { element -> (element ?: error(NULL_ELEMENT)) as E }
}
