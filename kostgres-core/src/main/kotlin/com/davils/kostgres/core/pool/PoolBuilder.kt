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

package com.davils.kostgres.core.pool

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Sizes the pools of a database: the pool of the primary and the pool of every replica each get these settings.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class PoolBuilder internal constructor() : ValidatingBuilder<PoolConfiguration>() {
    override val subject: String get() = "pool"

    /**
     * The most connections of a pool, from 1 to the largest pool size of `Limits`; ten by default. A pool larger than
     * 64 is reported as a warning, because PostgreSQL serves many connections poorly.
     *
     * @since 1.0.0
     */
    public var maxSize: Int = DEFAULT_MAX_SIZE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many idle connections a pool keeps open, from 0 to [maxSize], or `null` to keep the pool at its full size,
     * the default, so a burst never waits for connections to be opened.
     *
     * @since 1.0.0
     */
    public var minIdle: Int? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a call waits for a free connection, at least 250 milliseconds; five seconds by default. It is the whole
     * wait: the admission of Kostgres and the pool share it.
     *
     * @since 1.0.0
     */
    public var borrowTimeout: Duration = DEFAULT_BORROW_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long checking a connection before it is handed out may take, at least 250 milliseconds and shorter than the
     * borrow timeout; three seconds by default.
     *
     * @since 1.0.0
     */
    public var validationTimeout: Duration = DEFAULT_VALIDATION_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a connection lives at most before the pool replaces it, at least thirty seconds; thirty minutes by
     * default. Replacing connections spreads load after a failover and picks up rotated credentials.
     *
     * @since 1.0.0
     */
    public var maxLifetime: Duration = DEFAULT_MAX_LIFETIME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long an idle connection above [minIdle] stays open, at least ten seconds; ten minutes by default.
     *
     * @since 1.0.0
     */
    public var idleTimeout: Duration = DEFAULT_IDLE_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the pool checks an idle connection, at least thirty seconds and shorter than the largest lifetime; two
     * minutes by default.
     *
     * @since 1.0.0
     */
    public var keepalive: Duration = DEFAULT_KEEPALIVE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a connection may be borrowed before the pool reports it as leaked, at least two seconds, or `null` to
     * never report one.
     *
     * @since 1.0.0
     */
    public var leakDetection: Duration? = null
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): PoolConfiguration = PoolConfiguration(this)

    /**
     * The defaults of a pool.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most connections of a pool unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_SIZE: Int = 10

        /**
         * How long a call waits for a free connection unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_BORROW_TIMEOUT: Duration = 5.seconds

        /**
         * How long checking a connection may take unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_VALIDATION_TIMEOUT: Duration = 3.seconds

        /**
         * How long a connection lives at most unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_MAX_LIFETIME: Duration = 30.minutes

        /**
         * How long an idle connection stays open unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_IDLE_TIMEOUT: Duration = 10.minutes

        /**
         * How often an idle connection is checked unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_KEEPALIVE: Duration = 2.minutes
    }
}
