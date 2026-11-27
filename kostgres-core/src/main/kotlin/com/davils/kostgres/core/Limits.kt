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

package com.davils.kostgres.core

/**
 * The hard limits of Kostgres. Every input is checked against them before work that grows with it, and nothing is
 * truncated silently.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The most characters of an identifier, as PostgreSQL stores names.
     *
     * @since 1.0.0
     */
    public const val MAX_IDENTIFIER_LENGTH: Int = 63

    /**
     * The most characters of a host name.
     *
     * @since 1.0.0
     */
    public const val MAX_HOST_LENGTH: Int = 253

    /**
     * The most hosts of an endpoint, the primary included.
     *
     * @since 1.0.0
     */
    public const val MAX_HOSTS: Int = 16

    /**
     * The most replicas of a database.
     *
     * @since 1.0.0
     */
    public const val MAX_REPLICAS: Int = 16

    /**
     * The most connections of one pool.
     *
     * @since 1.0.0
     */
    public const val MAX_POOL_SIZE: Int = 1_024

    /**
     * The most characters of the text of a statement.
     *
     * @since 1.0.0
     */
    public const val MAX_STATEMENT_LENGTH: Int = 1_048_576

    /**
     * The most parameters of a statement, as the protocol of PostgreSQL counts them.
     *
     * @since 1.0.0
     */
    public const val MAX_PARAMETERS: Int = 65_535

    /**
     * The most statements of one batch.
     *
     * @since 1.0.0
     */
    public const val MAX_BATCH_SIZE: Int = 100_000

    /**
     * The most rows a cursor fetches at once.
     *
     * @since 1.0.0
     */
    public const val MAX_FETCH_SIZE: Int = 100_000

    /**
     * The most rows a query collects into a list; a larger result is read with a cursor instead.
     *
     * @since 1.0.0
     */
    public const val MAX_COLLECTED_ROWS: Int = 1_000_000

    /**
     * The most savepoints nested inside one another.
     *
     * @since 1.0.0
     */
    public const val MAX_SAVEPOINT_DEPTH: Int = 64

    /**
     * The most characters of a tenant.
     *
     * @since 1.0.0
     */
    public const val MAX_TENANT_LENGTH: Int = 63

    /**
     * The most characters of the name of an application or an operation, as PostgreSQL keeps `application_name`.
     *
     * @since 1.0.0
     */
    public const val MAX_APPLICATION_NAME_LENGTH: Int = 63

    /**
     * The most columns of a `COPY` statement.
     *
     * @since 1.0.0
     */
    public const val MAX_COPY_COLUMNS: Int = 1_600
}
