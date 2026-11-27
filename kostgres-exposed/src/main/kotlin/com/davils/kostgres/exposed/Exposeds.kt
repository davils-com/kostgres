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

package com.davils.kostgres.exposed

import com.davils.kostgres.core.Database

/**
 * Lets Exposed run on this database. Close the result once it is no longer needed, since Exposed keeps a registry
 * of its databases.
 *
 * @receiver the database.
 * @param configure describes how Exposed runs.
 * @return the database for Exposed.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
 * @since 1.0.0
 */
public fun Database.exposed(configure: ExposedBuilder.() -> Unit = {}): ExposedDatabase {
    val builder = ExposedBuilder()
    builder.configure()
    return ExposedDatabase(database = this, configuration = builder.build())
}
