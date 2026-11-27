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
 * Tunes a session lock. Invalid options fail the lock with `Invalid` before anything reaches the server.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class SessionLockOptionsBuilder internal constructor() : ValidatingBuilder<SessionLockOptions>() {
    override val subject: String get() = "session lock options"

    /**
     * Whether the lock is exclusive or shared; exclusive by default.
     *
     * @since 1.0.0
     */
    public var mode: LockMode = LockMode.Exclusive
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long to wait for a lock another session holds; zero by default, so a held lock fails at once.
     *
     * @since 1.0.0
     */
    public var wait: Duration = Duration.ZERO
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the connection that holds the lock is checked while the block runs; five seconds by default. When a
     * check finds it broken, the block is cancelled, because the lock is gone with the connection.
     *
     * @since 1.0.0
     */
    public var heartbeat: Duration = DEFAULT_HEARTBEAT
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): SessionLockOptions = SessionLockOptions(this)

    private companion object {
        private val DEFAULT_HEARTBEAT: Duration = 5.seconds
    }
}
