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
 * What stands between a database and PostgreSQL.
 *
 * @since 1.0.0
 */
public enum class Profile {
    /**
     * The connections reach PostgreSQL directly, or through a pooler in session mode; the default.
     *
     * @since 1.0.0
     */
    Direct,

    /**
     * The connections reach a pooler in transaction mode, such as PgBouncer, which hands every transaction to any
     * server connection. Kostgres then keeps no state beyond a transaction: it prepares no statement on the server and
     * caches none, sets every setting for the transaction only, and refuses session locks, leader elections and
     * `LISTEN` with `Unsupported`. The validation reports a prepare threshold other than 0 and a schema of the
     * endpoint, which would be a setting of the session.
     *
     * @since 1.0.0
     */
    TransactionPooler,
}
