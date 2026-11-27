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

/**
 * A migration on the way from the source to the schema, as the migrator planned or applied it.
 *
 * @property version the version.
 * @property description what the migration does.
 * @since 1.0.0
 */
public class Step(public val version: String, public val description: String) {
    override fun equals(other: Any?): Boolean =
        other is Step && other.version == version && other.description == description

    override fun hashCode(): Int = version.hashCode() * HASH_FACTOR + description.hashCode()

    override fun toString(): String = "Step(version=$version, description=$description)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
