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

package com.davils.kostgres.core.endpoint

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kostgres.core.name.Identifier
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Names the server of a database: its host, its port, the database and the hosts the driver fails over to.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class EndpointBuilder internal constructor() : ValidatingBuilder<Endpoint>() {
    override val subject: String get() = "endpoint"

    internal val failovers: MutableList<Pair<String, Port>> = mutableListOf()

    /**
     * The host of the primary, a host name or an IP address; `localhost` by default.
     *
     * @since 1.0.0
     */
    public var host: String = DEFAULT_HOST
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The port of the primary; [ServerAddress.DEFAULT_PORT] by default.
     *
     * @since 1.0.0
     */
    public var port: Port = ServerAddress.DEFAULT_PORT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The database; required. One to 63 letters, digits, underscores, dots and hyphens, starting with a letter, a
     * digit or an underscore.
     *
     * @since 1.0.0
     */
    public var database: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The schema every session starts in, or `null` to keep the search path of the role.
     *
     * @since 1.0.0
     */
    public var schema: Identifier? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a host that could not be reached or turned out not to be the primary is tried last, after the other
     * hosts; ten seconds by default. Each database keeps this knowledge to itself.
     *
     * @since 1.0.0
     */
    public var hostRecheck: Duration = DEFAULT_HOST_RECHECK
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds a host Kostgres tries, one after the other, when the hosts before it cannot be reached or are no primary;
     * a host counts as the primary only when it is not in recovery, which every new connection checks.
     *
     * @param host the host name or IP address.
     * @param port the port; [ServerAddress.DEFAULT_PORT] by default.
     * @since 1.0.0
     */
    public fun failover(host: String, port: Port = ServerAddress.DEFAULT_PORT) {
        checkOpen()
        failovers += host to port
    }

    override fun assemble(): Endpoint = Endpoint(this)

    /**
     * The defaults of an endpoint.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The host of the primary unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_HOST: String = "localhost"

        /**
         * How long the driver trusts what it learned about a host unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_HOST_RECHECK: Duration = 10.seconds
    }
}
