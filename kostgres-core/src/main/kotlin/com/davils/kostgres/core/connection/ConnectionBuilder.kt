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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.size.DataSize
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Tunes the connections of a database: how long opening, logging in, waiting for an answer and cancelling may take,
 * and how statements are prepared and sent.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ConnectionBuilder internal constructor() : ValidatingBuilder<ConnectionConfiguration>() {
    override val subject: String get() = "connection"

    /**
     * How long opening the socket to a host may take, in whole seconds; ten seconds by default.
     *
     * @since 1.0.0
     */
    public var connectTimeout: Duration = DEFAULT_CONNECT_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long opening a connection and logging in may take, in whole seconds and not shorter than the connect
     * timeout; fifteen seconds by default.
     *
     * @since 1.0.0
     */
    public var loginTimeout: Duration = DEFAULT_LOGIN_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the driver waits for any answer of the server, in whole seconds and longer than the statement timeout
     * of every transaction; sixty seconds by default. It is the last line of defence against a server that stopped
     * answering.
     *
     * @since 1.0.0
     */
    public var socketTimeout: Duration = DEFAULT_SOCKET_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a cancellation may take before Kostgres aborts the connection, in whole seconds; ten seconds by
     * default.
     *
     * @since 1.0.0
     */
    public var cancelTimeout: Duration = DEFAULT_CANCEL_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the socket sends TCP keep-alives, so a dead peer is noticed; on by default.
     *
     * @since 1.0.0
     */
    public var isKeepAlive: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the socket sends small packets at once; on by default.
     *
     * @since 1.0.0
     */
    public var isTcpNoDelay: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often a statement runs before the driver prepares it on the server, from 0 to 1000; five by default. Zero
     * never prepares a statement on the server, which a pooler in transaction mode needs.
     *
     * @since 1.0.0
     */
    public var prepareThreshold: Int = DEFAULT_PREPARE_THRESHOLD
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many prepared statements the driver keeps per connection, from 0 to 10000; 256 by default.
     *
     * @since 1.0.0
     */
    public var statementCacheSize: Int = DEFAULT_STATEMENT_CACHE_SIZE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the driver rewrites a batch of inserts into one multi-row insert; on by default.
     *
     * @since 1.0.0
     */
    public var isBatchRewritten: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How much of a result the driver may hold in memory before it fails the statement, or `null` for no limit of its
     * own; a cursor keeps a result small regardless.
     *
     * @since 1.0.0
     */
    public var maxResultBuffer: DataSize? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many rows a cursor fetches at once unless a call says otherwise, from 1 to the largest fetch size of
     * `Limits`; 256 by default.
     *
     * @since 1.0.0
     */
    public var fetchSize: Int = DEFAULT_FETCH_SIZE
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): ConnectionConfiguration = ConnectionConfiguration(this)

    /**
     * The defaults of a connection.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How long opening the socket to a host may take unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_CONNECT_TIMEOUT: Duration = 10.seconds

        /**
         * How long opening a connection and logging in may take unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LOGIN_TIMEOUT: Duration = 15.seconds

        /**
         * How long the driver waits for any answer unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_SOCKET_TIMEOUT: Duration = 60.seconds

        /**
         * How long a cancellation may take unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_CANCEL_TIMEOUT: Duration = 10.seconds

        /**
         * How often a statement runs before it is prepared unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PREPARE_THRESHOLD: Int = 5

        /**
         * How many prepared statements are kept unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_STATEMENT_CACHE_SIZE: Int = 256

        /**
         * How many rows a cursor fetches at once unless another count is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_FETCH_SIZE: Int = 256
    }
}
