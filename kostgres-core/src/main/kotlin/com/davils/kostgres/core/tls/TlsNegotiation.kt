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

package com.davils.kostgres.core.tls

/**
 * How a connection starts TLS.
 *
 * @property driverValue the value of the `sslNegotiation` property of the driver.
 * @since 1.0.0
 */
public enum class TlsNegotiation(internal val driverValue: String) {
    /**
     * The connection asks the server for TLS first, as every PostgreSQL server understands; the default.
     *
     * @since 1.0.0
     */
    Postgres("postgres"),

    /**
     * The connection starts with the TLS handshake at once, saving a round trip; the server must be PostgreSQL 17 or
     * newer, and the TLS context must offer the application protocol `postgresql`.
     *
     * @since 1.0.0
     */
    Direct("direct"),
}
