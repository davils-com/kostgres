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

package com.davils.kostgres.migration

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.name.Identifier
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes a migrator. Invalid options fail [com.davils.kostgres.migration.migrator] with an exception, since they
 * are a mistake in code.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class MigratorBuilder internal constructor() : ValidatingBuilder<MigratorConfiguration>() {
    override val subject: String get() = "migrator"

    /**
     * The table Flyway records the applied migrations in; `flyway_schema_history` by default.
     *
     * @since 1.0.0
     */
    public var table: Identifier = DEFAULT_TABLE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The schema the migrations run in and the table lives in, or `null` for the search path of the role.
     *
     * @since 1.0.0
     */
    public var schema: Identifier? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the migrator creates [schema] when it is missing; `false` by default.
     *
     * @since 1.0.0
     */
    public var isSchemaCreated: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The role that owns the schema and runs the migrations, such as an owner role separate from the role of the
     * application, or `null` for the credentials of the database.
     *
     * @since 1.0.0
     */
    public var owner: Credentials? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a statement of a migration may run; thirty minutes by default.
     *
     * @since 1.0.0
     */
    public var statementTimeout: Duration = DEFAULT_STATEMENT_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a statement of a migration waits for a lock, shorter than [statementTimeout]; ten seconds by default,
     * so a migration fails instead of blocking the traffic of the application behind it.
     *
     * @since 1.0.0
     */
    public var lockTimeout: Duration = DEFAULT_LOCK_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): MigratorConfiguration = MigratorConfiguration(this)

    private companion object {
        private val DEFAULT_TABLE: Identifier = Identifier("flyway_schema_history")
        private val DEFAULT_STATEMENT_TIMEOUT: Duration = 30.minutes
        private val DEFAULT_LOCK_TIMEOUT: Duration = 10.seconds
    }
}
