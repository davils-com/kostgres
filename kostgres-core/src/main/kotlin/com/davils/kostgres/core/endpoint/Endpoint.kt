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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.core.endpoint

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.internal.validation.wholeSeconds
import com.davils.kostgres.core.name.Identifier
import kotlin.time.Duration

private const val MAX_DATABASE_LENGTH: Int = 63

/**
 * The server of a database, as [EndpointBuilder] describes it.
 *
 * @since 1.0.0
 */
public class Endpoint internal constructor(builder: EndpointBuilder) : Validatable {
    private val primaryHost: Host? = Host.parseOrNull(builder.host)
    private val primaryPort: Port = builder.port
    private val failoverHosts: List<Pair<Host?, Port>> =
        builder.failovers.map { (host, port) -> Host.parseOrNull(host) to port }

    /**
     * The database.
     *
     * @since 1.0.0
     */
    public val database: String = builder.database

    /**
     * The schema every session starts in, or `null`.
     *
     * @since 1.0.0
     */
    public val schema: Identifier? = builder.schema

    /**
     * How long a host that could not be reached or was no primary is tried last.
     *
     * @since 1.0.0
     */
    public val hostRecheck: Duration = builder.hostRecheck

    /**
     * The primary first, then the hosts the driver fails over to, in order.
     *
     * @since 1.0.0
     */
    public val addresses: List<ServerAddress> = buildList {
        primaryHost?.let { host -> add(ServerAddress(host, primaryPort)) }
        failoverHosts.forEach { (host, port) -> host?.let { found -> add(ServerAddress(found, port)) } }
    }.immutableList()

    private val host: Host? get() = primaryHost

    private val failovers: List<Pair<Host?, Port>> get() = failoverHosts

    override fun ValidationScope.validate() {
        if (primaryHost == null) fail(::host, "must be a host name or an IP address", ViolationCodes.INVALID_HOST)
        if (primaryPort == Port.MIN) fail(::host, "must not use port 0", ViolationCodes.INVALID_HOST)
        each(::failovers, failoverHosts) { (host, port) -> checked(host, port) }
        if (addresses.distinct().size != addresses.size) {
            fail(::failovers, "must not name a host twice", ViolationCodes.INVALID_HOST)
        }
        if (failoverHosts.size + 1 > Limits.MAX_HOSTS) {
            fail(::failovers, "must name at most ${Limits.MAX_HOSTS - 1} hosts", ViolationCodes.INVALID_HOST)
        }
        wholeSeconds(::hostRecheck, hostRecheck)
        if (isDatabase(database)) return
        fail(
            ::database,
            "must be 1 to $MAX_DATABASE_LENGTH letters, digits, underscores, dots and hyphens",
            ViolationCodes.INVALID_DATABASE,
        )
    }

    override fun toString(): String = "Endpoint(addresses=$addresses, database=$database)"

    private fun ValidationScope.checked(host: Host?, port: Port) {
        if (host == null) fail("must be a host name or an IP address", ViolationCodes.INVALID_HOST)
        if (port == Port.MIN) fail("must not use port 0", ViolationCodes.INVALID_HOST)
    }

    private fun isDatabase(name: String): Boolean {
        if (name.isEmpty() || name.length > MAX_DATABASE_LENGTH) return false
        val first = name.first()
        val isStart = first.isAsciiLetterOrDigit() || first == '_'
        return isStart && name.all { character -> character.isAsciiLetterOrDigit() || character in "_.-" }
    }

    private fun Char.isAsciiLetterOrDigit(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'
}
