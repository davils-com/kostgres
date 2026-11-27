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

package com.davils.kostgres.core.resilience

import com.davils.kontinuity.bulkhead.BulkheadConfig
import com.davils.kontinuity.circuitbreaker.CircuitBreakerConfig
import com.davils.kontinuity.core.backoff.Backoff
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.internal.validation.within

/**
 * The resilience as [ResilienceBuilder] describes it.
 *
 * @since 1.0.0
 */
public class ResilienceConfiguration internal constructor(builder: ResilienceBuilder) : Validatable {
    /**
     * How often a transaction is tried at most, the first attempt included, from 1 to 10; three by default.
     *
     * @since 1.0.0
     */
    public val attempts: Int = builder.attempts

    /**
     * How long a transaction waits before its next attempt; an exponential backoff from 20 milliseconds to one second
     * with equal jitter by default.
     *
     * @since 1.0.0
     */
    public val backoff: Backoff = builder.backoff

    /**
     * The circuit breaker in front of the server, or `null` for none, the default. It counts the failures of the
     * server and of the connection, never the failures of the work itself, such as a unique violation.
     *
     * @since 1.0.0
     */
    public val circuitBreaker: CircuitBreakerConfig? = builder.circuitBreaker

    /**
     * The bulkhead that limits the concurrent transactions of the database, or `null` for none, the default; the pool
     * limits them regardless.
     *
     * @since 1.0.0
     */
    public val bulkhead: BulkheadConfig? = builder.bulkhead

    private companion object {
        private const val MAX_ATTEMPTS: Int = 10
    }

    override fun ValidationScope.validate() {
        within(::attempts, attempts, 1..MAX_ATTEMPTS)
    }

    override fun toString(): String = "ResilienceConfiguration(attempts=$attempts, backoff=$backoff, " +
        "circuitBreaker=${circuitBreaker != null}, bulkhead=${bulkhead != null})"
}
