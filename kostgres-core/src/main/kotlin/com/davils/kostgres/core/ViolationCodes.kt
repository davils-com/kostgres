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

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of a database reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A host is not a host name or an IP address, uses port 0, or is named twice.
     *
     * @since 1.0.0
     */
    public val INVALID_HOST: ViolationCode = ViolationCode("kostgres.invalid-host")

    /**
     * The name of a database is not one Kostgres connects to.
     *
     * @since 1.0.0
     */
    public val INVALID_DATABASE: ViolationCode = ViolationCode("kostgres.invalid-database")

    /**
     * A name, such as the name of the database or of the application, is invalid.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kostgres.invalid-name")

    /**
     * A duration is not positive, not finite or out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kostgres.invalid-duration")

    /**
     * A size or a count is out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_SIZE: ViolationCode = ViolationCode("kostgres.invalid-size")

    /**
     * Two limits contradict each other, such as a lock timeout that is not shorter than the statement timeout.
     *
     * @since 1.0.0
     */
    public val TIMEOUT_ORDER: ViolationCode = ViolationCode("kostgres.timeout-order")

    /**
     * A pool is larger than PostgreSQL serves well.
     *
     * @since 1.0.0
     */
    public val LARGE_POOL: ViolationCode = ViolationCode("kostgres.large-pool")

    /**
     * TLS was not configured; every connection needs it unless it is switched off explicitly.
     *
     * @since 1.0.0
     */
    public val TLS_REQUIRED: ViolationCode = ViolationCode("kostgres.tls-required")

    /**
     * TLS is switched off.
     *
     * @since 1.0.0
     */
    public val TLS_DISABLED: ViolationCode = ViolationCode("kostgres.tls-disabled")

    /**
     * A password would travel without TLS.
     *
     * @since 1.0.0
     */
    public val PLAINTEXT_PASSWORD: ViolationCode = ViolationCode("kostgres.plaintext-password")

    /**
     * The TLS configuration does not fit the connection, such as a direct negotiation without the `postgresql`
     * application protocol, or a login without a password but also without a client certificate.
     *
     * @since 1.0.0
     */
    public val TLS_MISMATCH: ViolationCode = ViolationCode("kostgres.tls-mismatch")

    /**
     * The TLS context neither verifies that the certificate of the server names its host nor pins the key of the
     * server, so any certificate its trust anchors issued would be accepted for the database.
     *
     * @since 1.0.0
     */
    public val TLS_UNVERIFIED: ViolationCode = ViolationCode("kostgres.tls-unverified")

    /**
     * The TLS context offers TLS 1.2 next to TLS 1.3; every supported PostgreSQL speaks TLS 1.3.
     *
     * @since 1.0.0
     */
    public val TLS_LEGACY: ViolationCode = ViolationCode("kostgres.tls-legacy")

    /**
     * An option contradicts the profile of the database, such as server-side prepared statements behind a pooler in
     * transaction mode.
     *
     * @since 1.0.0
     */
    public val PROFILE_CONFLICT: ViolationCode = ViolationCode("kostgres.profile-conflict")
}
