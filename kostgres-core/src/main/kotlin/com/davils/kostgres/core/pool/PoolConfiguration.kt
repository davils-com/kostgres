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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.internal.validation.atLeast
import com.davils.kostgres.core.internal.validation.shorter
import com.davils.kostgres.core.internal.validation.within
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The pool as [PoolBuilder] describes it.
 *
 * @since 1.0.0
 */
public class PoolConfiguration internal constructor(builder: PoolBuilder) : Validatable {
    /**
     * The most connections of a pool, from 1 to the largest pool size of `Limits`; ten by default. A pool larger than
     * 64 is reported as a warning, because PostgreSQL serves many connections poorly.
     *
     * @since 1.0.0
     */
    public val maxSize: Int = builder.maxSize

    /**
     * How many idle connections a pool keeps open, from 0 to [maxSize], or `null` to keep the pool at its full size,
     * the default, so a burst never waits for connections to be opened.
     *
     * @since 1.0.0
     */
    public val minIdle: Int? = builder.minIdle

    /**
     * How long a call waits for a free connection, at least 250 milliseconds; five seconds by default. It is the whole
     * wait: the admission of Kostgres and the pool share it.
     *
     * @since 1.0.0
     */
    public val borrowTimeout: Duration = builder.borrowTimeout

    /**
     * How long checking a connection before it is handed out may take, at least 250 milliseconds and shorter than the
     * borrow timeout; three seconds by default.
     *
     * @since 1.0.0
     */
    public val validationTimeout: Duration = builder.validationTimeout

    /**
     * How long a connection lives at most before the pool replaces it, at least thirty seconds; thirty minutes by
     * default. Replacing connections spreads load after a failover and picks up rotated credentials.
     *
     * @since 1.0.0
     */
    public val maxLifetime: Duration = builder.maxLifetime

    /**
     * How long an idle connection above [minIdle] stays open, at least ten seconds; ten minutes by default.
     *
     * @since 1.0.0
     */
    public val idleTimeout: Duration = builder.idleTimeout

    /**
     * How often the pool checks an idle connection, at least thirty seconds and shorter than the largest lifetime; two
     * minutes by default.
     *
     * @since 1.0.0
     */
    public val keepalive: Duration = builder.keepalive

    /**
     * How long a connection may be borrowed before the pool reports it as leaked, at least two seconds, or `null` to
     * never report one.
     *
     * @since 1.0.0
     */
    public val leakDetection: Duration? = builder.leakDetection

    /**
     * How many idle connections a pool keeps open: [minIdle], or [maxSize] when it is not set.
     *
     * @since 1.0.0
     */
    public val idle: Int get() = minIdle ?: maxSize

    override fun ValidationScope.validate() {
        within(::maxSize, maxSize, 1..Limits.MAX_POOL_SIZE)
        if (maxSize > LARGE_POOL) warn(::maxSize, "is larger than PostgreSQL serves well", ViolationCodes.LARGE_POOL)
        minIdle?.let { count -> within(::minIdle, count, 0..maxSize) }
        atLeast(property = ::borrowTimeout, duration = borrowTimeout, minimum = MIN_BORROW_TIMEOUT)
        atLeast(property = ::validationTimeout, duration = validationTimeout, minimum = MIN_BORROW_TIMEOUT)
        shorter(::validationTimeout, validationTimeout, ::borrowTimeout)
        atLeast(property = ::maxLifetime, duration = maxLifetime, minimum = MIN_LIFETIME)
        atLeast(property = ::idleTimeout, duration = idleTimeout, minimum = MIN_IDLE_TIMEOUT)
        atLeast(property = ::keepalive, duration = keepalive, minimum = MIN_KEEPALIVE)
        shorter(::keepalive, keepalive, ::maxLifetime)
        val leak = leakDetection ?: return
        atLeast(property = ::leakDetection, duration = leak, minimum = MIN_LEAK_DETECTION)
    }

    override fun toString(): String =
        "PoolConfiguration(maxSize=$maxSize, minIdle=${minIdle ?: NONE}, borrowTimeout=$borrowTimeout, validationTimeout=$validationTimeout, maxLifetime=$maxLifetime, idleTimeout=$idleTimeout, keepalive=$keepalive, leakDetection=${leakDetection ?: NONE})"

    private companion object {
        private const val LARGE_POOL: Int = 64
        private const val NONE: String = "none"
        private val MIN_BORROW_TIMEOUT: Duration = 250.milliseconds
        private val MIN_LIFETIME: Duration = 30.seconds
        private val MIN_IDLE_TIMEOUT: Duration = 10.seconds
        private val MIN_KEEPALIVE: Duration = 30.seconds
        private val MIN_LEAK_DETECTION: Duration = 2.seconds
    }
}
