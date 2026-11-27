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

import com.davils.kostgres.core.Database

/**
 * Builds a migrator of this database that applies the migrations of [source].
 *
 * @receiver the database.
 * @param source the migrations.
 * @param configure describes the migrator.
 * @return the migrator.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
 * @since 1.0.0
 */
public fun Database.migrator(source: MigrationSource, configure: MigratorBuilder.() -> Unit = {}): Migrator {
    val builder = MigratorBuilder()
    builder.configure()
    return Migrator(database = this, source = source, configuration = builder.build())
}
