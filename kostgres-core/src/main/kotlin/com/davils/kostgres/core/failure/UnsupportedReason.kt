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

package com.davils.kostgres.core.failure

/**
 * Why Kostgres refused to work with a server, a role or a request.
 *
 * @since 1.0.0
 */
public enum class UnsupportedReason {
    /**
     * The server runs a version of PostgreSQL older than the oldest version Kostgres supports.
     *
     * @since 1.0.0
     */
    ServerVersion,

    /**
     * The database does not store its text as UTF-8.
     *
     * @since 1.0.0
     */
    ServerEncoding,

    /**
     * The server reads a backslash in a string literal as an escape, because `standard_conforming_strings` is off for
     * the role or the database, so Kostgres could no longer tell a literal from a parameter in the text of a statement.
     *
     * @since 1.0.0
     */
    NonStandardStrings,

    /**
     * Tenancy is on, but the role is a superuser or bypasses row level security, or may switch to such a role with
     * `SET ROLE`, so the tenants would not be kept apart.
     *
     * @since 1.0.0
     */
    PrivilegedRole,

    /**
     * The primary starts every transaction read-only, because `default_transaction_read_only` is on for the role or
     * the database, so it could not take a single write.
     *
     * @since 1.0.0
     */
    ReadOnlyPrimary,

    /**
     * A tenant does not name a valid schema, so tenancy by schemas cannot reach its data.
     *
     * @since 1.0.0
     */
    TenantSchema,

    /**
     * The work needs a session of its own, such as a session lock, a leader election or `LISTEN`, which a pooler in
     * transaction mode cannot give.
     *
     * @since 1.0.0
     */
    TransactionPooler,

    /**
     * A role without a password would log in, but the TLS context presents no client certificate, so the login would
     * rest on the server trusting the network.
     *
     * @since 1.0.0
     */
    NoClientCertificate,

    /**
     * Token credentials were handed to a database without TLS. A token travels as a password in clear text, so
     * Kostgres sends it only over TLS.
     *
     * @since 1.0.0
     */
    TokenWithoutTls,

    /**
     * The work needs TLS, such as rotating the material of the TLS context, but the database has TLS switched off.
     *
     * @since 1.0.0
     */
    TlsDisabled,

    /**
     * The payload of a notification does not fit the limit of PostgreSQL of fewer than 8000 bytes.
     *
     * @since 1.0.0
     */
    PayloadTooLarge,

    /**
     * A query returned more rows than the most collected rows of `Limits`; such a result is read with a cursor.
     *
     * @since 1.0.0
     */
    ResultTooLarge,

    /**
     * Savepoints were nested deeper than the largest savepoint depth of `Limits`.
     *
     * @since 1.0.0
     */
    SavepointDepth,

    /**
     * A test double that has no connection was asked for one.
     *
     * @since 1.0.0
     */
    NoConnection,
}
