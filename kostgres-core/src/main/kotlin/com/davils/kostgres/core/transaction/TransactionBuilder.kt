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

package com.davils.kostgres.core.transaction

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Sets the defaults of every transaction of a database: its isolation and the limits PostgreSQL enforces on it. A
 * single call may tighten or loosen them through its options.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TransactionBuilder internal constructor() : ValidatingBuilder<TransactionDefaults>() {
    override val subject: String get() = "transactions"

    /**
     * The isolation level; [Isolation.ReadCommitted] by default.
     *
     * @since 1.0.0
     */
    public var isolation: Isolation = Isolation.ReadCommitted
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a statement waits for a lock, shorter than the statement timeout; five seconds by default.
     *
     * @since 1.0.0
     */
    public var lockTimeout: Duration = DEFAULT_LOCK_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a single statement may run, not longer than the transaction timeout and shorter than the socket timeout
     * of the connections; thirty seconds by default.
     *
     * @since 1.0.0
     */
    public var statementTimeout: Duration = DEFAULT_STATEMENT_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a transaction may stay idle between two statements before the server ends it; one minute by default.
     *
     * @since 1.0.0
     */
    public var idleTimeout: Duration = DEFAULT_IDLE_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a whole transaction may take; five minutes by default.
     *
     * @since 1.0.0
     */
    public var timeout: Duration = DEFAULT_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): TransactionDefaults = TransactionDefaults(this)

    /**
     * The defaults of a transactions.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How long a statement waits for a lock unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LOCK_TIMEOUT: Duration = 5.seconds

        /**
         * How long a statement may run unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_STATEMENT_TIMEOUT: Duration = 30.seconds

        /**
         * How long a transaction may stay idle unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_IDLE_TIMEOUT: Duration = 1.minutes

        /**
         * How long a transaction may take unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_TIMEOUT: Duration = 5.minutes
    }
}
