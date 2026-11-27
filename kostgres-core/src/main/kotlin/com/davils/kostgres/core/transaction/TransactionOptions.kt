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

import com.davils.kore.core.budget.Deadline
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.internal.validation.notLonger
import com.davils.kostgres.core.internal.validation.positive
import com.davils.kostgres.core.internal.validation.shorter
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.replica.ReadPreference
import kotlin.time.Duration

/**
 * The options of a single transaction, as [TransactionOptionsBuilder] describes them.
 *
 * @since 1.0.0
 */
public class TransactionOptions internal constructor(builder: TransactionOptionsBuilder) : Validatable {
    /**
     * What the transaction does, such as `billing.charge`: lower-case letters, digits, dots, hyphens and underscores,
     * at most 32 characters; `transaction` by default. It names the span of the transaction and is shown in
     * `pg_stat_activity` behind the application name, unless the two together are longer than the 63 characters
     * PostgreSQL keeps; then the application name stays as it is.
     *
     * @since 1.0.0
     */
    public val operation: String = builder.operation

    /**
     * The isolation level.
     *
     * @since 1.0.0
     */
    public val isolation: Isolation = builder.isolation

    /**
     * Whether the transaction may be tried again after a failure the server rolled back; on by default. Turn it off
     * for a block with effects outside the database that must not repeat.
     *
     * @since 1.0.0
     */
    public val isRetried: Boolean = builder.isRetried

    /**
     * How long a statement waits for a lock, shorter than the statement timeout.
     *
     * @since 1.0.0
     */
    public val lockTimeout: Duration = builder.lockTimeout

    /**
     * How long a single statement may run, not longer than the transaction timeout and shorter than the socket timeout
     * of the connections.
     *
     * @since 1.0.0
     */
    public val statementTimeout: Duration = builder.statementTimeout

    /**
     * How long the transaction may stay idle between two statements.
     *
     * @since 1.0.0
     */
    public val idleTimeout: Duration = builder.idleTimeout

    /**
     * How long the whole transaction may take. A shorter deadline of the calling coroutine shortens it further.
     *
     * @since 1.0.0
     */
    public val timeout: Duration = builder.timeout

    /**
     * Where a transaction that only reads runs; ignored by a transaction that writes.
     *
     * @since 1.0.0
     */
    public val preference: ReadPreference = builder.preference

    /**
     * A position a replica must have replayed before it serves the read, such as the position of an earlier commit, or
     * `null` for any current replica.
     *
     * @since 1.0.0
     */
    public val after: Position? = builder.after

    /**
     * Whether the commit reads the position of the primary.
     *
     * @since 1.0.0
     */
    public val isPositionTracked: Boolean = builder.isPositionTracked

    /**
     * The deadline of the work the transaction belongs to, such as the deadline of a request, or `null` for none. It
     * caps the statement and the transaction timeout by what is left of it, and a transaction whose deadline already
     * passed fails with a timeout of the kind `Deadline` before it reaches the server.
     *
     * @since 1.0.0
     */
    public val deadline: Deadline? = builder.deadline

    /**
     * Whether the transaction may only read.
     *
     * @since 1.0.0
     */
    public val isReadOnly: Boolean = builder.isReadOnly

    private val socketTimeout: Duration = builder.socketTimeout

    override fun ValidationScope.validate() {
        if (!isOperation(operation)) {
            fail(
                ::operation,
                "must be 1 to $MAX_OPERATION_LENGTH letters, digits, dots and dashes",
                ViolationCodes.INVALID_NAME,
            )
        }
        positive(::lockTimeout, lockTimeout)
        positive(::statementTimeout, statementTimeout)
        positive(::idleTimeout, idleTimeout)
        positive(::timeout, timeout)
        shorter(::lockTimeout, lockTimeout, ::statementTimeout)
        notLonger(::statementTimeout, statementTimeout, ::timeout)
        shorter(::statementTimeout, statementTimeout, ::socketTimeout)
    }

    override fun toString(): String = "TransactionOptions(operation=$operation, isolation=$isolation, " +
        "isReadOnly=$isReadOnly, isRetried=$isRetried)"

    private companion object {
        private const val MAX_OPERATION_LENGTH: Int = 32

        private fun isOperation(name: String): Boolean {
            if (name.isEmpty() || name.length > MAX_OPERATION_LENGTH) return false
            return name.all(::isOperationCharacter)
        }

        private fun isOperationCharacter(character: Char): Boolean =
            character in 'a'..'z' || character in '0'..'9' || character in "._-"
    }
}
