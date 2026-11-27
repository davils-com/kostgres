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

import kotlin.time.Duration

/**
 * What a run of the migrator applied.
 *
 * @property applied the migrations it applied, in order; empty when the schema was current.
 * @property version the version of the schema afterwards, or `null` without migrations.
 * @property duration how long the run took.
 * @since 1.0.0
 */
public class Migrated(public val applied: List<Step>, public val version: String?, public val duration: Duration) {
    override fun equals(other: Any?): Boolean =
        other is Migrated && other.applied == applied && other.version == version && other.duration == duration

    override fun hashCode(): Int = listOf(applied, version, duration).hashCode()

    override fun toString(): String = "Migrated(applied=${applied.size}, version=${version ?: NONE})"

    private companion object {
        private const val NONE: String = "none"
    }
}
