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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.internal.validation.notLonger
import com.davils.kostgres.core.internal.validation.positive
import com.davils.kostgres.core.internal.validation.shorter
import kotlin.time.Duration

/**
 * The defaults of every transaction, as [TransactionBuilder] describes them.
 *
 * @since 1.0.0
 */
public class TransactionDefaults internal constructor(builder: TransactionBuilder) : Validatable {
    /**
     * The isolation level; [Isolation.ReadCommitted] by default.
     *
     * @since 1.0.0
     */
    public val isolation: Isolation = builder.isolation

    /**
     * How long a statement waits for a lock, shorter than the statement timeout; five seconds by default.
     *
     * @since 1.0.0
     */
    public val lockTimeout: Duration = builder.lockTimeout

    /**
     * How long a single statement may run, not longer than the transaction timeout and shorter than the socket timeout
     * of the connections; thirty seconds by default.
     *
     * @since 1.0.0
     */
    public val statementTimeout: Duration = builder.statementTimeout

    /**
     * How long a transaction may stay idle between two statements before the server ends it; one minute by default.
     *
     * @since 1.0.0
     */
    public val idleTimeout: Duration = builder.idleTimeout

    /**
     * How long a whole transaction may take; five minutes by default.
     *
     * @since 1.0.0
     */
    public val timeout: Duration = builder.timeout

    override fun ValidationScope.validate() {
        positive(::lockTimeout, lockTimeout)
        positive(::statementTimeout, statementTimeout)
        positive(::idleTimeout, idleTimeout)
        positive(::timeout, timeout)
        shorter(::lockTimeout, lockTimeout, ::statementTimeout)
        notLonger(::statementTimeout, statementTimeout, ::timeout)
    }

    override fun toString(): String =
        "TransactionDefaults(isolation=$isolation, lockTimeout=$lockTimeout, statementTimeout=$statementTimeout, idleTimeout=$idleTimeout, timeout=$timeout)"
}
