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

package com.davils.kostgres.core.connection

import com.davils.kore.core.size.DataSize
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.internal.validation.wholeSeconds
import com.davils.kostgres.core.internal.validation.within
import kotlin.time.Duration

/**
 * The connection as [ConnectionBuilder] describes it.
 *
 * @since 1.0.0
 */
public class ConnectionConfiguration internal constructor(builder: ConnectionBuilder) : Validatable {
    /**
     * How long opening the socket to a host may take, in whole seconds; ten seconds by default.
     *
     * @since 1.0.0
     */
    public val connectTimeout: Duration = builder.connectTimeout

    /**
     * How long opening a connection and logging in may take, in whole seconds and not shorter than the connect
     * timeout; fifteen seconds by default.
     *
     * @since 1.0.0
     */
    public val loginTimeout: Duration = builder.loginTimeout

    /**
     * How long the driver waits for any answer of the server, in whole seconds and longer than the statement timeout
     * of every transaction; sixty seconds by default. It is the last line of defence against a server that stopped
     * answering.
     *
     * @since 1.0.0
     */
    public val socketTimeout: Duration = builder.socketTimeout

    /**
     * How long a cancellation may take before Kostgres aborts the connection, in whole seconds; ten seconds by
     * default.
     *
     * @since 1.0.0
     */
    public val cancelTimeout: Duration = builder.cancelTimeout

    /**
     * Whether the socket sends TCP keep-alives, so a dead peer is noticed; on by default.
     *
     * @since 1.0.0
     */
    public val isKeepAlive: Boolean = builder.isKeepAlive

    /**
     * Whether the socket sends small packets at once; on by default.
     *
     * @since 1.0.0
     */
    public val isTcpNoDelay: Boolean = builder.isTcpNoDelay

    /**
     * How often a statement runs before the driver prepares it on the server, from 0 to 1000; five by default. Zero
     * never prepares a statement on the server, which a pooler in transaction mode needs.
     *
     * @since 1.0.0
     */
    public val prepareThreshold: Int = builder.prepareThreshold

    /**
     * How many prepared statements the driver keeps per connection, from 0 to 10000; 256 by default.
     *
     * @since 1.0.0
     */
    public val statementCacheSize: Int = builder.statementCacheSize

    /**
     * Whether the driver rewrites a batch of inserts into one multi-row insert; on by default.
     *
     * @since 1.0.0
     */
    public val isBatchRewritten: Boolean = builder.isBatchRewritten

    /**
     * How much of a result the driver may hold in memory before it fails the statement, or `null` for no limit of its
     * own; a cursor keeps a result small regardless.
     *
     * @since 1.0.0
     */
    public val maxResultBuffer: DataSize? = builder.maxResultBuffer

    /**
     * How many rows a cursor fetches at once unless a call says otherwise, from 1 to the largest fetch size of
     * `Limits`; 256 by default.
     *
     * @since 1.0.0
     */
    public val fetchSize: Int = builder.fetchSize

    override fun ValidationScope.validate() {
        wholeSeconds(::connectTimeout, connectTimeout)
        wholeSeconds(::loginTimeout, loginTimeout)
        wholeSeconds(::socketTimeout, socketTimeout)
        wholeSeconds(::cancelTimeout, cancelTimeout)
        within(::prepareThreshold, prepareThreshold, 0..MAX_PREPARE_THRESHOLD)
        within(::statementCacheSize, statementCacheSize, 0..MAX_STATEMENT_CACHE_SIZE)
        within(::fetchSize, fetchSize, 1..Limits.MAX_FETCH_SIZE)
        val buffer = maxResultBuffer
        if (buffer != null && buffer == DataSize.ZERO) {
            fail(::maxResultBuffer, "must be larger than zero when it is set", ViolationCodes.INVALID_SIZE)
        }
        if (loginTimeout >= connectTimeout) return
        fail(::loginTimeout, "must not be shorter than connectTimeout", ViolationCodes.TIMEOUT_ORDER)
    }

    override fun toString(): String =
        "ConnectionConfiguration(connectTimeout=$connectTimeout, loginTimeout=$loginTimeout, socketTimeout=$socketTimeout, cancelTimeout=$cancelTimeout, isKeepAlive=$isKeepAlive, isTcpNoDelay=$isTcpNoDelay, prepareThreshold=$prepareThreshold, statementCacheSize=$statementCacheSize, isBatchRewritten=$isBatchRewritten, maxResultBuffer=${maxResultBuffer ?: NONE}, fetchSize=$fetchSize)"

    private companion object {
        private const val NONE: String = "none"
        private const val MAX_PREPARE_THRESHOLD: Int = 1_000
        private const val MAX_STATEMENT_CACHE_SIZE: Int = 10_000
    }
}
