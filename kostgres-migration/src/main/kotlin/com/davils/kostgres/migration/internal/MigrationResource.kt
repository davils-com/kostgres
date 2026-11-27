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

package com.davils.kostgres.migration.internal

import com.davils.kostgres.migration.Migration
import org.flywaydb.core.api.resource.LoadableResource
import java.io.Reader
import java.io.StringReader

internal class MigrationResource(private val migration: Migration) : LoadableResource() {
    private val name: String = nameOf(migration)

    override fun read(): Reader = StringReader(migration.script)

    override fun getAbsolutePath(): String = SCHEME + name

    override fun getAbsolutePathOnDisk(): String = SCHEME + name

    override fun getFilename(): String = name

    override fun getRelativePath(): String = name

    private companion object {
        private const val SCHEME: String = "kostgres:"

        private fun nameOf(migration: Migration): String {
            val description = migration.description.replace(oldChar = ' ', newChar = '_')
            return "V${migration.version}__$description.sql"
        }
    }
}
