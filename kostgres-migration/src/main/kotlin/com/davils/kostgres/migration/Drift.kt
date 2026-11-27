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
 * A difference between an applied migration and the source.
 *
 * @property version the version, or `null` for a migration without one.
 * @property description the description as it was applied.
 * @property kind how it differs.
 * @since 1.0.0
 */
public class Drift(public val version: String?, public val description: String, public val kind: DriftKind) {
    override fun equals(other: Any?): Boolean =
        other is Drift && other.version == version && other.description == description && other.kind == kind

    override fun hashCode(): Int = listOf(version, description, kind).hashCode()

    override fun toString(): String = "Drift(version=${version ?: NONE}, description=$description, kind=$kind)"

    private companion object {
        private const val NONE: String = "none"
    }
}
