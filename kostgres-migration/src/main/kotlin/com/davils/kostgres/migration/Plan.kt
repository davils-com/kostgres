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
 * What a dry run of the migrator found: the migrations it would apply, the drift it would refuse to apply over and
 * the version of the schema now.
 *
 * @property pending the migrations not applied yet, in order.
 * @property drifts the differences between the applied migrations and the source.
 * @property version the version of the schema, or `null` before the first migration.
 * @since 1.0.0
 */
public class Plan(public val pending: List<Step>, public val drifts: List<Drift>, public val version: String?) {
    /**
     * Whether the schema matches the source: nothing is pending and nothing drifted.
     *
     * @since 1.0.0
     */
    public val isCurrent: Boolean get() = pending.isEmpty() && drifts.isEmpty()

    override fun equals(other: Any?): Boolean =
        other is Plan && other.pending == pending && other.drifts == drifts && other.version == version

    override fun hashCode(): Int = listOf(pending, drifts, version).hashCode()

    override fun toString(): String = "Plan(pending=${pending.size}, drifts=${drifts.size}, version=${version ?: NONE})"

    private companion object {
        private const val NONE: String = "none"
    }
}
