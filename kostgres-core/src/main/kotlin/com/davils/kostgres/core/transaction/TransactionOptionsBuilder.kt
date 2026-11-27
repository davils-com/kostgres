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
import com.davils.kore.core.budget.Deadline
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.replica.ReplicaConfiguration
import kotlin.time.Duration

/**
 * Tunes a single call of `transaction`, `read` or `committed`. Every option starts from the defaults of the database;
 * invalid options fail the call with `Invalid` before anything reaches the server. A call that joins a transaction it
 * runs inside keeps the isolation of that transaction and can only tighten its timeouts.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TransactionOptionsBuilder internal constructor(
    defaults: TransactionDefaults,
    replicas: ReplicaConfiguration,
    internal val socketTimeout: Duration,
    internal val isReadOnly: Boolean,
) : ValidatingBuilder<TransactionOptions>() {
    override val subject: String get() = "transaction options"

    /**
     * What the transaction does, such as `billing.charge`: lower-case letters, digits, dots, hyphens and underscores,
     * at most 32 characters; `transaction` by default. It names the span of the transaction and is shown in
     * `pg_stat_activity` behind the application name, unless the two together are longer than the 63 characters
     * PostgreSQL keeps; then the application name stays as it is.
     *
     * @since 1.0.0
     */
    public var operation: String = DEFAULT_OPERATION
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The isolation level.
     *
     * @since 1.0.0
     */
    public var isolation: Isolation = defaults.isolation
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the transaction may be tried again after a failure the server rolled back; on by default. Turn it off
     * for a block with effects outside the database that must not repeat.
     *
     * @since 1.0.0
     */
    public var isRetried: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a statement waits for a lock, shorter than the statement timeout.
     *
     * @since 1.0.0
     */
    public var lockTimeout: Duration = defaults.lockTimeout
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a single statement may run, not longer than the transaction timeout and shorter than the socket timeout
     * of the connections.
     *
     * @since 1.0.0
     */
    public var statementTimeout: Duration = defaults.statementTimeout
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the transaction may stay idle between two statements.
     *
     * @since 1.0.0
     */
    public var idleTimeout: Duration = defaults.idleTimeout
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the whole transaction may take. A shorter deadline of the calling coroutine shortens it further.
     *
     * @since 1.0.0
     */
    public var timeout: Duration = defaults.timeout
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Where a transaction that only reads runs; ignored by a transaction that writes.
     *
     * @since 1.0.0
     */
    public var preference: ReadPreference = replicas.preference
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * A position a replica must have replayed before it serves the read, such as the position of an earlier commit, or
     * `null` for any current replica.
     *
     * @since 1.0.0
     */
    public var after: Position? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the commit reads the position of the primary.
     *
     * @since 1.0.0
     */
    public var isPositionTracked: Boolean = replicas.isPositionTracked
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The deadline of the work the transaction belongs to, such as the deadline of a request, or `null` for none. It
     * caps the statement and the transaction timeout by what is left of it, and a transaction whose deadline already
     * passed fails with a timeout of the kind `Deadline` before it reaches the server.
     *
     * @since 1.0.0
     */
    public var deadline: Deadline? = null
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): TransactionOptions = TransactionOptions(this)

    /**
     * The defaults of a transaction options.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * What a transaction does unless another operation is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_OPERATION: String = "transaction"
    }
}
