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

package com.davils.kostgres.notification

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Describes a notifier. Invalid options fail [notifier] with an exception, since they are a mistake in code.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class NotifierBuilder internal constructor() : ValidatingBuilder<NotifierConfiguration>() {
    override val subject: String get() = "notifier"

    /**
     * How many notifications a subscription buffers before it lags, from 1 to 65 536; 256 by default.
     *
     * @since 1.0.0
     */
    public var bufferCapacity: Int = DEFAULT_BUFFER
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the listener waits for notifications in one call to the server; one second by default. A new
     * subscription takes effect at once regardless, since the notifier wakes the listener.
     *
     * @since 1.0.0
     */
    public var pollInterval: Duration = DEFAULT_POLL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the listener waits before it opens its connection again for the first time; 100 milliseconds by
     * default, growing with jitter up to [maxRetry].
     *
     * @since 1.0.0
     */
    public var retry: Duration = DEFAULT_RETRY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The longest the listener waits between two attempts to open its connection; ten seconds by default.
     *
     * @since 1.0.0
     */
    public var maxRetry: Duration = DEFAULT_MAX_RETRY
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): NotifierConfiguration = NotifierConfiguration(this)

    private companion object {
        private const val DEFAULT_BUFFER: Int = 256
        private val DEFAULT_POLL: Duration = 1.seconds
        private val DEFAULT_RETRY: Duration = 100.milliseconds
        private val DEFAULT_MAX_RETRY: Duration = 10.seconds
    }
}
