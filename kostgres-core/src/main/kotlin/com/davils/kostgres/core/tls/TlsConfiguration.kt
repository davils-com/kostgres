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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.TlsVersion

/**
 * The tls as [TlsBuilder] describes it.
 *
 * @since 1.0.0
 */
public class TlsConfiguration internal constructor(builder: TlsBuilder) : Validatable {
    /**
     * The krypt context every connection uses; required unless TLS is switched off. The application keeps it and
     * rotates its material through `TlsContext.rotate`, which every new connection picks up.
     *
     * @since 1.0.0
     */
    public val context: TlsContext? = builder.context

    /**
     * Whether TLS is switched off, so every connection travels in plain text; off by default, and reported as a
     * warning when it is on. A password is never sent without TLS unless the database explicitly allows it.
     *
     * @since 1.0.0
     */
    public val isDisabled: Boolean = builder.isDisabled

    /**
     * Whether the SCRAM exchange is bound to the TLS session; [ChannelBinding.Prefer] by default.
     *
     * @since 1.0.0
     */
    public val channelBinding: ChannelBinding = builder.channelBinding

    /**
     * How a connection starts TLS; [TlsNegotiation.Postgres] by default.
     *
     * @since 1.0.0
     */
    public val negotiation: TlsNegotiation = builder.negotiation

    /**
     * Whether the connections speak TLS.
     *
     * @since 1.0.0
     */
    public val isEnabled: Boolean get() = !isDisabled

    /**
     * Whether the context presents a client certificate, so a role can log in without a password.
     *
     * @since 1.0.0
     */
    public val hasClientIdentity: Boolean get() = context?.run { configuration.identities.isNotEmpty() } == true

    override fun ValidationScope.validate() {
        if (!isDisabled) return secured(context)
        warn(::isDisabled, "sends every connection in plain text", ViolationCodes.TLS_DISABLED)
        if (context != null) fail(::context, "is set, but TLS is switched off", ViolationCodes.TLS_MISMATCH)
        if (channelBinding == ChannelBinding.Require) {
            fail(::channelBinding, "needs TLS to bind the login to", ViolationCodes.TLS_MISMATCH)
        }
    }

    private fun ValidationScope.secured(client: TlsContext?) {
        if (client == null) {
            fail(::context, "is required unless TLS is switched off", ViolationCodes.TLS_REQUIRED)
            return
        }
        if (client.configuration.role != TlsRole.Client) {
            fail(::context, "must be a context of the client role", ViolationCodes.TLS_MISMATCH)
        }
        verified(client)
        val hasPostgresProtocol = APPLICATION_PROTOCOL in client.configuration.applicationProtocols
        if (negotiation == TlsNegotiation.Postgres || hasPostgresProtocol) return
        fail(::negotiation, "needs the application protocol postgresql in the TLS context", ViolationCodes.TLS_MISMATCH)
    }

    private fun ValidationScope.verified(client: TlsContext) {
        val settings = client.configuration
        if (!settings.isHostnameVerified && settings.trust.pins == null) {
            fail(::context, UNVERIFIED, ViolationCodes.TLS_UNVERIFIED)
        }
        if (TlsVersion.Tls12 in settings.versions) {
            warn(::context, "offers TLS 1.2 next to TLS 1.3", ViolationCodes.TLS_LEGACY)
        }
    }

    override fun toString(): String =
        "TlsConfiguration(isEnabled=$isEnabled, channelBinding=$channelBinding, negotiation=$negotiation)"

    private companion object {
        private const val APPLICATION_PROTOCOL: String = "postgresql"
        private const val UNVERIFIED: String = "neither verifies the host name of the server nor pins its key"
    }
}
