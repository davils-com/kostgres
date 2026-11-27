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

package com.davils.kostgres.core.internal.tenancy

import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.tenancy.TenancyConfiguration
import com.davils.kostgres.core.tenancy.TenancyMode

internal class Tenancy(private val configuration: TenancyConfiguration) {
    suspend fun scope(): TenantScope = when (configuration.mode) {
        TenancyMode.Disabled -> UNSCOPED
        TenancyMode.Row -> resolved(::rowsOf)
        TenancyMode.Schema -> resolved(::schemaOf)
    }

    private suspend fun resolved(scoped: (String) -> TenantScope): TenantScope {
        val tenant = configuration.resolver.tenant()
        if (tenant == null || !isTenant(tenant)) return TenantScope.Refused(DatabaseFailure.NoTenant)
        return scoped(tenant)
    }

    private fun rowsOf(tenant: String): TenantScope =
        TenantScope.Open(tenant = tenant, settings = mapOf(configuration.setting to tenant))

    private fun schemaOf(tenant: String): TenantScope {
        val schema = Identifier.parseOrNull(configuration.schemaPrefix + tenant)
            ?: return TenantScope.Refused(DatabaseFailure.Unsupported(UnsupportedReason.TenantSchema))
        val path = listOf(schema) + configuration.sharedSchemas
        val rendered = path.joinToString { identifier -> identifier.quoted }
        return TenantScope.Open(tenant = tenant, settings = mapOf(SEARCH_PATH to rendered))
    }

    private fun isTenant(tenant: String): Boolean = tenant.isNotBlank() &&
        tenant.length <= Limits.MAX_TENANT_LENGTH &&
        tenant.none { character -> character.isISOControl() }

    companion object {
        const val SEARCH_PATH: String = "search_path"
        private val UNSCOPED: TenantScope = TenantScope.Open(tenant = null, settings = emptyMap())
    }
}
