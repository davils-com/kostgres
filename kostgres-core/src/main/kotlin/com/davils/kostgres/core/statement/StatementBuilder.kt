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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kostgres.core.internal.statement.Bound
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import java.math.BigDecimal
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Binds the named parameters of a statement, such as `:id`, to values. A `null` value binds SQL `NULL` of the type.
 *
 * Every parameter of the statement must get a value, and every value must belong to a parameter; a parameter that
 * occurs several times is bound once. Binding the same name twice keeps the last value.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class StatementBuilder internal constructor() {
    internal val values: MutableMap<String, Bound<*>> = linkedMapOf()

    internal val identifiers: MutableMap<String, String> = linkedMapOf()

    /**
     * Binds [name] to the name [value], such as a table chosen at run time. The parameter becomes [value] quoted in
     * the text of the statement, not a bound value; an [Identifier] holds nothing but lower-case letters, digits and
     * underscores, so it can never end its quotes.
     *
     * @param name the parameter without its colon.
     * @param value the name.
     * @since 1.0.0
     */
    public fun identifier(name: String, value: Identifier) {
        identifiers[name] = value.quoted
    }

    /**
     * Binds [name] to the name [value] with its schema, quoted part by part, as [identifier] does.
     *
     * @param name the parameter without its colon.
     * @param value the name.
     * @since 1.0.0
     */
    public fun identifier(name: String, value: QualifiedName) {
        identifiers[name] = value.quoted
    }

    /**
     * Binds [name] to [value] as [type].
     *
     * @param T the Kotlin type of the value.
     * @param name the parameter without its colon.
     * @param type the type of the parameter.
     * @param value the value, or `null` for SQL `NULL`.
     * @since 1.0.0
     */
    public fun <T : Any> bind(name: String, type: SqlType<T>, value: T?) {
        values[name] = Bound(type, value)
    }

    /**
     * Binds [name] to [value] as [SqlType.Text].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun text(name: String, value: String?): Unit = bind(name, SqlType.Text, value)

    /**
     * Binds [name] to [value] as [SqlType.Int4].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun int(name: String, value: Int?): Unit = bind(name, SqlType.Int4, value)

    /**
     * Binds [name] to [value] as [SqlType.Int8].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun long(name: String, value: Long?): Unit = bind(name, SqlType.Int8, value)

    /**
     * Binds [name] to [value] as [SqlType.Float8].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun double(name: String, value: Double?): Unit = bind(name, SqlType.Float8, value)

    /**
     * Binds [name] to [value] as [SqlType.Numeric].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun decimal(name: String, value: BigDecimal?): Unit = bind(name, SqlType.Numeric, value)

    /**
     * Binds [name] to [value] as [SqlType.Bool].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun boolean(name: String, value: Boolean?): Unit = bind(name, SqlType.Bool, value)

    /**
     * Binds [name] to [value] as [SqlType.Bytea].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun bytes(name: String, value: ByteArray?): Unit = bind(name, SqlType.Bytea, value)

    /**
     * Binds [name] to [value] as [SqlType.Uuid].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun uuid(name: String, value: Uuid?): Unit = bind(name, SqlType.Uuid, value)

    /**
     * Binds [name] to [value] as [SqlType.Timestamptz].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun instant(name: String, value: Instant?): Unit = bind(name, SqlType.Timestamptz, value)

    /**
     * Binds [name] to [value] as [SqlType.Date].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun date(name: String, value: LocalDate?): Unit = bind(name, SqlType.Date, value)

    /**
     * Binds [name] to [value] as [SqlType.Timestamp].
     *
     * @param name the parameter.
     * @param value the value.
     * @since 1.0.0
     */
    public fun dateTime(name: String, value: LocalDateTime?): Unit = bind(name, SqlType.Timestamp, value)

    /**
     * Binds [name] to the JSON document [value] as [SqlType.Jsonb].
     *
     * @param name the parameter.
     * @param value the document as its text.
     * @since 1.0.0
     */
    public fun json(name: String, value: String?): Unit = bind(name, SqlType.Jsonb, value)

    /**
     * Binds [name] to [value] as [SqlType.TextArray].
     *
     * @param name the parameter.
     * @param value the elements.
     * @since 1.0.0
     */
    public fun texts(name: String, value: List<String>?): Unit = bind(name, SqlType.TextArray, value)

    /**
     * Binds [name] to [value] as [SqlType.Int8Array].
     *
     * @param name the parameter.
     * @param value the elements.
     * @since 1.0.0
     */
    public fun longs(name: String, value: List<Long>?): Unit = bind(name, SqlType.Int8Array, value)

    /**
     * Binds [name] to [value] as [SqlType.UuidArray].
     *
     * @param name the parameter.
     * @param value the elements.
     * @since 1.0.0
     */
    public fun uuids(name: String, value: List<Uuid>?): Unit = bind(name, SqlType.UuidArray, value)
}
