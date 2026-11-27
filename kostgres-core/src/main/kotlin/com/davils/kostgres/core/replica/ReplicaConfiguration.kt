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

package com.davils.kostgres.core.replica

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.size.DataSize
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.endpoint.Host
import com.davils.kostgres.core.endpoint.ServerAddress
import com.davils.kostgres.core.internal.validation.atLeast
import com.davils.kostgres.core.internal.validation.positive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The replicas as [ReplicaBuilder] describes it.
 *
 * @since 1.0.0
 */
public class ReplicaConfiguration internal constructor(builder: ReplicaBuilder) : Validatable {
    /**
     * Where a read runs unless its options say otherwise; [ReadPreference.Primary] by default, so replicas are only
     * used when a read asks for them.
     *
     * @since 1.0.0
     */
    public val preference: ReadPreference = builder.preference

    /**
     * How far a serving replica may lag behind the primary in bytes of the log; 16 MiB by default.
     *
     * @since 1.0.0
     */
    public val maxLag: DataSize = builder.maxLag

    /**
     * How long ago a serving replica may have replayed the last transaction of the primary that it knows; thirty
     * seconds by default. A replica of an idle primary replays nothing and is still current, so only the byte lag
     * decides for it.
     *
     * @since 1.0.0
     */
    public val maxDelay: Duration = builder.maxDelay

    /**
     * How often every replica is checked, at least 100 milliseconds; five seconds by default.
     *
     * @since 1.0.0
     */
    public val checkInterval: Duration = builder.checkInterval

    /**
     * How long a read that waits for a position may wait for a replica to replay it before it falls back; zero by
     * default, so it falls back at once.
     *
     * @since 1.0.0
     */
    public val catchUpTimeout: Duration = builder.catchUpTimeout

    /**
     * Whether a transaction that writes reads the position of the primary after its commit, so a later read can wait
     * for it; off by default, because it costs a statement.
     *
     * @since 1.0.0
     */
    public val isPositionTracked: Boolean = builder.isPositionTracked

    private val parsed: List<Pair<Host?, Port>> = builder.hosts.map { (host, port) -> Host.parseOrNull(host) to port }

    /**
     * The replicas, in the order they were added.
     *
     * @since 1.0.0
     */
    public val addresses: List<ServerAddress> = addressesOf(parsed)

    private val hosts: List<Pair<Host?, Port>> get() = parsed

    override fun ValidationScope.validate() {
        each(::hosts, parsed) { (host, port) ->
            if (host == null) fail("must be a host name or an IP address", ViolationCodes.INVALID_HOST)
            if (port == Port.MIN) fail("must not use port 0", ViolationCodes.INVALID_HOST)
        }
        if (addresses.distinct().size != addresses.size) {
            fail(::hosts, "must not name a replica twice", ViolationCodes.INVALID_HOST)
        }
        if (parsed.size > Limits.MAX_REPLICAS) {
            fail(::hosts, "must name at most ${Limits.MAX_REPLICAS} replicas", ViolationCodes.INVALID_HOST)
        }
        positive(::maxDelay, maxDelay)
        atLeast(property = ::checkInterval, duration = checkInterval, minimum = MIN_CHECK_INTERVAL)
        if (!catchUpTimeout.isFinite() || catchUpTimeout.isNegative()) {
            fail(::catchUpTimeout, "must be finite and not negative", ViolationCodes.INVALID_DURATION)
        }
        if (maxLag != DataSize.ZERO) return
        fail(::maxLag, "must be larger than zero", ViolationCodes.INVALID_SIZE)
    }

    override fun toString(): String = "ReplicaConfiguration(addresses=$addresses, preference=$preference)"

    private companion object {
        private val MIN_CHECK_INTERVAL: Duration = 100.milliseconds

        private fun addressesOf(parsed: List<Pair<Host?, Port>>): List<ServerAddress> {
            val addresses = parsed.mapNotNull { (host, port) -> host?.let { found -> ServerAddress(found, port) } }
            return addresses.immutableList()
        }
    }
}
