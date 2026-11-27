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

package com.davils.kostgres.core.lock

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Tunes a leader election. Invalid options fail the election with `Invalid` before it starts.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ElectionOptionsBuilder internal constructor() : ValidatingBuilder<ElectionOptions>() {
    override val subject: String get() = "election options"

    /**
     * How often a leader checks the connection that holds its lock; five seconds by default. A shorter heartbeat
     * notices a lost connection sooner and costs one round trip per beat.
     *
     * @since 1.0.0
     */
    public var heartbeat: Duration = DEFAULT_HEARTBEAT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a candidate waits before it tries again for the first time; one second by default. Every further
     * attempt waits longer, with full jitter, up to [maxRetry].
     *
     * @since 1.0.0
     */
    public var retry: Duration = DEFAULT_RETRY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The longest a candidate waits between two attempts; thirty seconds by default, and at least [retry].
     *
     * @since 1.0.0
     */
    public var maxRetry: Duration = DEFAULT_MAX_RETRY
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): ElectionOptions = ElectionOptions(this)

    private companion object {
        private val DEFAULT_HEARTBEAT: Duration = 5.seconds
        private val DEFAULT_RETRY: Duration = 1.seconds
        private val DEFAULT_MAX_RETRY: Duration = 30.seconds
    }
}
