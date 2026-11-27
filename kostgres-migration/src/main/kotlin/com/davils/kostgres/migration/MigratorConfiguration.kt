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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.name.Identifier
import kotlin.time.Duration

/**
 * The description of a migrator, built by [MigratorBuilder].
 *
 * @since 1.0.0
 */
public class MigratorConfiguration internal constructor(builder: MigratorBuilder) : Validatable {
    /**
     * The table of the applied migrations.
     *
     * @since 1.0.0
     */
    public val table: Identifier = builder.table

    /**
     * The schema of the migrations, or `null` for the search path of the role.
     *
     * @since 1.0.0
     */
    public val schema: Identifier? = builder.schema

    /**
     * Whether a missing schema is created.
     *
     * @since 1.0.0
     */
    public val isSchemaCreated: Boolean = builder.isSchemaCreated

    /**
     * The role that runs the migrations, or `null` for the credentials of the database.
     *
     * @since 1.0.0
     */
    public val owner: Credentials? = builder.owner

    /**
     * How long a statement of a migration may run.
     *
     * @since 1.0.0
     */
    public val statementTimeout: Duration = builder.statementTimeout

    /**
     * How long a statement of a migration waits for a lock.
     *
     * @since 1.0.0
     */
    public val lockTimeout: Duration = builder.lockTimeout

    override fun ValidationScope.validate() {
        if (!statementTimeout.isPositive() || !statementTimeout.isFinite()) {
            fail(::statementTimeout, "must be positive and finite", ViolationCodes.INVALID_DURATION)
        }
        if (!lockTimeout.isPositive() || lockTimeout >= statementTimeout) {
            fail(::lockTimeout, "must be positive and shorter than statementTimeout", ViolationCodes.TIMEOUT_ORDER)
        }
    }

    override fun toString(): String = "MigratorConfiguration(table=$table, schema=${schema ?: NONE})"

    private companion object {
        private const val NONE: String = "none"
    }
}
