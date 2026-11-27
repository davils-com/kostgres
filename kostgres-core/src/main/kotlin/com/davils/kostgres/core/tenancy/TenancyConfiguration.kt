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

package com.davils.kostgres.core.tenancy

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.name.Identifier

/**
 * The tenancy as [TenancyBuilder] describes it.
 *
 * @since 1.0.0
 */
public class TenancyConfiguration internal constructor(builder: TenancyBuilder) : Validatable {
    /**
     * How the tenants are kept apart; [TenancyMode.Disabled] by default.
     *
     * @since 1.0.0
     */
    public val mode: TenancyMode = builder.mode

    /**
     * The setting a transaction stores the tenant in for [TenancyMode.Row]: two identifiers separated by a dot;
     * `kostgres.tenant` by default.
     *
     * @since 1.0.0
     */
    public val setting: String = builder.setting

    /**
     * What the schema of a tenant starts with for [TenancyMode.Schema]: empty or lower-case letters, digits and
     * underscores starting with a letter or an underscore, but not with `pg_`; `tenant_` by default, so the tenant
     * `acme` searches `tenant_acme`.
     *
     * @since 1.0.0
     */
    public val schemaPrefix: String = builder.schemaPrefix

    /**
     * The schemas every tenant searches after its own for [TenancyMode.Schema]; `public` by default.
     *
     * @since 1.0.0
     */
    public val sharedSchemas: List<Identifier> = builder.sharedSchemas.immutableList()

    /**
     * Finds the tenant of the caller; the tenant of the principal of Kore by default.
     *
     * @since 1.0.0
     */
    public val resolver: TenantResolver = builder.resolver

    /**
     * Whether the database has tenants.
     *
     * @since 1.0.0
     */
    public val isEnabled: Boolean get() = mode != TenancyMode.Disabled

    override fun ValidationScope.validate() {
        if (!isSetting(
                setting,
            )
        ) {
            fail(::setting, "must be two identifiers separated by a dot", ViolationCodes.INVALID_NAME)
        }
        if (isPrefix(schemaPrefix)) return
        fail(::schemaPrefix, "must be empty or start an identifier outside pg_", ViolationCodes.INVALID_NAME)
    }

    override fun toString(): String = "TenancyConfiguration(mode=$mode, setting=$setting, " +
        "schemaPrefix=$schemaPrefix, sharedSchemas=$sharedSchemas)"

    private companion object {
        private const val SEPARATOR: Char = '.'
        private const val SYSTEM_PREFIX: String = "pg_"

        private fun isSetting(name: String): Boolean {
            val parts = name.split(SEPARATOR)
            return parts.size == 2 && parts.all { part -> Identifier.parseOrNull(part) != null }
        }

        private fun isPrefix(prefix: String): Boolean {
            val isIdentifier = prefix.isEmpty() || Identifier.parseOrNull(prefix) != null
            return isIdentifier && !prefix.startsWith(SYSTEM_PREFIX)
        }
    }
}
