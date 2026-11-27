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

/**
 * Declares the migrations of an [inMemory] source.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class InMemorySourceBuilder internal constructor() {
    internal val migrations: MutableList<Migration> = mutableListOf()

    /**
     * Adds the migration to [version].
     *
     * @param version the version.
     * @param description what the migration does.
     * @param script writes the SQL.
     * @throws IllegalArgumentException as [Migration] does, or if [version] was added before.
     * @since 1.0.0
     */
    public fun sql(version: String, description: String, script: () -> String) {
        require(migrations.none { migration -> migration.version == version }) { "A version is added once" }
        migrations += Migration(version = version, description = description, script = script())
    }
}
