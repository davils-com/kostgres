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

import com.davils.kostgres.core.failure.DatabaseFailure

/**
 * Why the migrator could not do what it was asked.
 *
 * @since 1.0.0
 */
public sealed interface MigrationFailure {
    /**
     * The database failed, such as a connection that could not be opened or a script the server refused.
     *
     * @property failure the failure of the database.
     * @since 1.0.0
     */
    public class Database(public val failure: DatabaseFailure) : MigrationFailure {
        override fun equals(other: Any?): Boolean = other is Database && other.failure == failure

        override fun hashCode(): Int = failure.hashCode()

        override fun toString(): String = "Database($failure)"
    }

    /**
     * The applied migrations differ from the source, so the migrator refuses to apply anything over them.
     *
     * @property drifts the differences.
     * @since 1.0.0
     */
    public class Drifted(public val drifts: List<Drift>) : MigrationFailure {
        override fun equals(other: Any?): Boolean = other is Drifted && other.drifts == drifts

        override fun hashCode(): Int = drifts.hashCode()

        override fun toString(): String = "Drifted(${drifts.size})"
    }

    /**
     * The source could not hand out its migrations, or two of them share a version.
     *
     * @property reason why, escaped for display.
     * @since 1.0.0
     */
    public class Source(public val reason: String) : MigrationFailure {
        override fun equals(other: Any?): Boolean = other is Source && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Source(reason=$reason)"
    }

    /**
     * Flyway refused the migrations without a failure of the database, such as a version applied out of order.
     *
     * @property reason why, escaped for display.
     * @since 1.0.0
     */
    public class Engine(public val reason: String) : MigrationFailure {
        override fun equals(other: Any?): Boolean = other is Engine && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Engine(reason=$reason)"
    }
}
