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

package com.davils.kostgres.core.replica

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.size.DataSize
import com.davils.kostgres.core.endpoint.ServerAddress
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Adds the replicas of a database and decides when one may serve a read. Kostgres checks every replica in the
 * background: a replica serves while it is reachable, replays the log of the primary, and lags behind it by no more
 * than [maxLag] bytes and [maxDelay] of time. A replica whose lag is unknown does not serve.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ReplicaBuilder internal constructor() : ValidatingBuilder<ReplicaConfiguration>() {
    override val subject: String get() = "replicas"

    /**
     * Where a read runs unless its options say otherwise; [ReadPreference.Primary] by default, so replicas are only
     * used when a read asks for them.
     *
     * @since 1.0.0
     */
    public var preference: ReadPreference = ReadPreference.Primary
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How far a serving replica may lag behind the primary in bytes of the log; 16 MiB by default.
     *
     * @since 1.0.0
     */
    public var maxLag: DataSize = DEFAULT_MAX_LAG
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long ago a serving replica may have replayed the last transaction of the primary that it knows; thirty
     * seconds by default. A replica of an idle primary replays nothing and is still current, so only the byte lag
     * decides for it.
     *
     * @since 1.0.0
     */
    public var maxDelay: Duration = DEFAULT_MAX_DELAY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often every replica is checked, at least 100 milliseconds; five seconds by default.
     *
     * @since 1.0.0
     */
    public var checkInterval: Duration = DEFAULT_CHECK_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a read that waits for a position may wait for a replica to replay it before it falls back; zero by
     * default, so it falls back at once.
     *
     * @since 1.0.0
     */
    public var catchUpTimeout: Duration = Duration.ZERO
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a transaction that writes reads the position of the primary after its commit, so a later read can wait
     * for it; off by default, because it costs a statement.
     *
     * @since 1.0.0
     */
    public var isPositionTracked: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    internal val hosts: MutableList<Pair<String, Port>> = mutableListOf()

    /**
     * Adds a replica.
     *
     * @param host the host name or IP address of the replica.
     * @param port the port; the default port of PostgreSQL unless another one is set.
     * @since 1.0.0
     */
    public fun replica(host: String, port: Port = ServerAddress.DEFAULT_PORT) {
        checkOpen()
        hosts += host to port
    }

    override fun assemble(): ReplicaConfiguration = ReplicaConfiguration(this)

    /**
     * The defaults of a replicas.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How far a serving replica may lag in bytes unless another size is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_MAX_LAG: DataSize = DataSize(16 * DataSize.MEBIBYTE)

        /**
         * How long ago a serving replica may have replayed unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_MAX_DELAY: Duration = 30.seconds

        /**
         * How often every replica is checked unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_CHECK_INTERVAL: Duration = 5.seconds
    }
}
