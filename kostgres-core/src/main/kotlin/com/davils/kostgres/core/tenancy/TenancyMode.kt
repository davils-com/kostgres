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

/**
 * How a database keeps its tenants apart.
 *
 * @since 1.0.0
 */
public enum class TenancyMode {
    /**
     * The database has no tenants; the default.
     *
     * @since 1.0.0
     */
    Disabled,

    /**
     * Every transaction sets the tenant of its caller as a setting that row level security policies of the
     * application read, such as `current_setting('kostgres.tenant')`. A role that is a superuser or bypasses row level
     * security, or that may switch to such a role with `SET ROLE`, is refused on every new connection.
     *
     * @since 1.0.0
     */
    Row,

    /**
     * Every transaction searches the schema of the tenant of its caller first, then the shared schemas, and fails if
     * that schema does not exist. A role that is a superuser or bypasses row level security, or that may switch to such
     * a role with `SET ROLE`, is refused on every new connection, as with tenancy by rows.
     *
     * @since 1.0.0
     */
    Schema,
}
