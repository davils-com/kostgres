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

package com.davils.kostgres.core.tenancy

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kostgres.core.name.Identifier

/**
 * Decides how a database keeps its tenants apart. Every transaction asks the resolver for the tenant of its caller and
 * fails with `NoTenant` when there is none; a call of one tenant never joins a transaction of another one.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TenancyBuilder internal constructor() : ValidatingBuilder<TenancyConfiguration>() {
    override val subject: String get() = "tenancy"

    /**
     * How the tenants are kept apart; [TenancyMode.Disabled] by default.
     *
     * @since 1.0.0
     */
    public var mode: TenancyMode = TenancyMode.Disabled
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The setting a transaction stores the tenant in for [TenancyMode.Row]: two identifiers separated by a dot;
     * `kostgres.tenant` by default.
     *
     * @since 1.0.0
     */
    public var setting: String = DEFAULT_SETTING
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What the schema of a tenant starts with for [TenancyMode.Schema]: empty or lower-case letters, digits and
     * underscores starting with a letter or an underscore, but not with `pg_`; `tenant_` by default, so the tenant
     * `acme` searches `tenant_acme`.
     *
     * @since 1.0.0
     */
    public var schemaPrefix: String = DEFAULT_SCHEMA_PREFIX
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The schemas every tenant searches after its own for [TenancyMode.Schema]; `public` by default.
     *
     * @since 1.0.0
     */
    public var sharedSchemas: List<Identifier> = DEFAULT_SHARED_SCHEMAS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Finds the tenant of the caller; the tenant of the principal of Kore by default.
     *
     * @since 1.0.0
     */
    public var resolver: TenantResolver = TenantResolver.PRINCIPAL
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): TenancyConfiguration = TenancyConfiguration(this)

    /**
     * The defaults of a tenancy.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The setting a transaction stores the tenant in unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_SETTING: String = "kostgres.tenant"

        /**
         * What the schema of a tenant starts with unless another prefix is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_SCHEMA_PREFIX: String = "tenant_"

        /**
         * The schemas every tenant searches after its own unless others are set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_SHARED_SCHEMAS: List<Identifier> = listOf(Identifier("public"))
    }
}
