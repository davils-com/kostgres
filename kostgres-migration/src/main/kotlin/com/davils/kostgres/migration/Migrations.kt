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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.migration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

private const val PREFIX: String = "V"
private const val SEPARATOR: String = "__"
private const val SUFFIX: String = ".sql"
private const val PATH_SEPARATOR: Char = '/'

/**
 * A source that holds its migrations in memory, declared in code.
 *
 * @param declare declares the migrations.
 * @return the source.
 * @throws IllegalArgumentException as [InMemorySourceBuilder.sql] does.
 * @since 1.0.0
 */
public fun inMemory(declare: InMemorySourceBuilder.() -> Unit): MigrationSource {
    val builder = InMemorySourceBuilder()
    builder.declare()
    val migrations = builder.migrations.immutableList()
    return MigrationSource { migrations }
}

/**
 * A source that reads exactly the resources [names] through [loader], such as `db/V1__init.sql`, and nothing else:
 * it never lists a directory or scans the class path. Every name ends in `V<version>__<description>.sql`, with
 * underscores in the description read as spaces.
 *
 * @param loader the class loader to read the resources with.
 * @param names the resources, each named once.
 * @return the source; reading it fails if a resource is missing or its name breaks the pattern.
 * @since 1.0.0
 */
public fun classpath(loader: ClassLoader, names: List<String>): MigrationSource {
    val listed = names.immutableList()
    return MigrationSource { listed.map { name -> loaded(loader, name) } }
}

private fun loaded(loader: ClassLoader, name: String): Migration {
    val file = name.substringAfterLast(PATH_SEPARATOR)
    require(file.startsWith(PREFIX) && file.endsWith(SUFFIX) && SEPARATOR in file) {
        "A migration is named V<version>__<description>.sql"
    }
    val stem = file.removePrefix(PREFIX).removeSuffix(SUFFIX)
    val version = stem.substringBefore(SEPARATOR).replace(oldChar = '_', newChar = '.')
    val description = stem.substringAfter(SEPARATOR).replace(oldChar = '_', newChar = ' ')
    val stream = requireNotNull(loader.getResourceAsStream(name)) { "A listed migration is missing" }
    val script = stream.use { input -> input.readBytes().decodeToString() }
    return Migration(version = version, description = description, script = script)
}
