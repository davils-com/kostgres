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

package com.davils.kostgres.exposed.table

import com.davils.kore.core.identity.UuidV7
import com.davils.kostgres.core.name.Identifier
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.CurrentTimestampWithTimeZone
import org.jetbrains.exposed.v1.datetime.timestampWithTimeZone
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlin.uuid.Uuid

/**
 * A table whose rows carry a time-ordered identity, when they were created and when they last changed. Declare a
 * table as an object that extends it.
 *
 * [id] is a UUID of version 7, made by the client when a row is inserted without one, so the identities of new rows
 * grow with time and keep the primary key index compact. [createdAt] and [updatedAt] default to the start of the
 * transaction that inserts the row; [updatedAtTrigger] keeps [updatedAt] current on every update.
 *
 * @param name the name of the table.
 * @param schema the schema of the table, or `null` for the search path.
 * @since 1.0.0
 */
public open class KostgresTable(name: Identifier, private val schema: Identifier? = null) :
    Table(listOfNotNull(schema?.value, name.value).joinToString(separator = SCHEMA_SEPARATOR)) {
    private val table: Identifier = name

    /**
     * The identity of the row, a UUID of version 7.
     *
     * @since 1.0.0
     */
    public val id: Column<Uuid> = uuid(ID).clientDefault { UuidV7.random().toKotlinUuid() }

    /**
     * When the row was created.
     *
     * @since 1.0.0
     */
    public val createdAt: Column<Instant> = stamped(CREATED_AT)

    /**
     * When the row last changed.
     *
     * @since 1.0.0
     */
    public val updatedAt: Column<Instant> = stamped(UPDATED_AT)

    override val primaryKey: PrimaryKey = PrimaryKey(id)

    /**
     * The statements that create the trigger which sets [updatedAt] to the start of the transaction on every update
     * of a row, for a migration of this table. The function of the trigger is shared by every table of the schema
     * and created or replaced with it.
     *
     * @return the statements, each ending in a semicolon.
     * @since 1.0.0
     */
    public fun updatedAtTrigger(): List<String> {
        val prefix = schema?.let { owner -> "${owner.quoted}$SCHEMA_SEPARATOR" }.orEmpty()
        val function = "$prefix$TOUCH"
        val trigger = Identifier("${table.value}$TRIGGER_SUFFIX").quoted
        return listOf(
            "create or replace function $function() returns trigger language plpgsql as " +
                "\$touch\$ begin new.$UPDATED_AT := now(); return new; end \$touch\$;",
            "create or replace trigger $trigger before update on $prefix${table.quoted} " +
                "for each row execute function $function();",
        )
    }

    private fun stamped(name: String): Column<Instant> {
        val stored = timestampWithTimeZone(name).defaultExpression(CurrentTimestampWithTimeZone)
        return stored.transform(
            wrap = { value -> value.toInstant().toKotlinInstant() },
            unwrap = { instant -> instant.toJavaInstant().atOffset(ZoneOffset.UTC) },
        )
    }

    private companion object {
        private const val ID: String = "id"
        private const val CREATED_AT: String = "created_at"
        private const val UPDATED_AT: String = "updated_at"
        private const val SCHEMA_SEPARATOR: String = "."
        private const val TOUCH: String = "kostgres_touch_updated_at"
        private const val TRIGGER_SUFFIX: String = "_touch_updated_at"
    }
}
