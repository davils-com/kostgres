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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.krypt.tls.TlsContext

/**
 * Secures the connections of a database with TLS. Every connection speaks TLS through a krypt `TlsContext` of the role
 * `Client`, which decides the protocol versions, the trust anchors, the pins, the revocation checks, the client
 * certificate and the host name check; Kostgres reads no trust store of its own. TLS can only be switched off
 * explicitly.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TlsBuilder internal constructor() : ValidatingBuilder<TlsConfiguration>() {
    override val subject: String get() = "tls"

    /**
     * The krypt context every connection uses; required unless TLS is switched off. The application keeps it and
     * rotates its material through `TlsContext.rotate`, which every new connection picks up.
     *
     * @since 1.0.0
     */
    public var context: TlsContext? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether TLS is switched off, so every connection travels in plain text; off by default, and reported as a
     * warning when it is on. A password is never sent without TLS unless the database explicitly allows it.
     *
     * @since 1.0.0
     */
    public var isDisabled: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the SCRAM exchange is bound to the TLS session; [ChannelBinding.Prefer] by default.
     *
     * @since 1.0.0
     */
    public var channelBinding: ChannelBinding = ChannelBinding.Prefer
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How a connection starts TLS; [TlsNegotiation.Postgres] by default.
     *
     * @since 1.0.0
     */
    public var negotiation: TlsNegotiation = TlsNegotiation.Postgres
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): TlsConfiguration = TlsConfiguration(this)
}
