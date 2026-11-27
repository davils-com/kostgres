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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes
import com.davils.kostgres.core.internal.validation.positive
import kotlin.time.Duration

/**
 * The options of a session lock, built by [SessionLockOptionsBuilder].
 *
 * @since 1.0.0
 */
public class SessionLockOptions internal constructor(builder: SessionLockOptionsBuilder) : Validatable {
    /**
     * Whether the lock is exclusive or shared.
     *
     * @since 1.0.0
     */
    public val mode: LockMode = builder.mode

    /**
     * How long to wait for a lock another session holds.
     *
     * @since 1.0.0
     */
    public val wait: Duration = builder.wait

    /**
     * How often the connection that holds the lock is checked.
     *
     * @since 1.0.0
     */
    public val heartbeat: Duration = builder.heartbeat

    override fun ValidationScope.validate() {
        if (wait.isNegative()) fail(::wait, "must not be negative", ViolationCodes.INVALID_DURATION)
        positive(::heartbeat, heartbeat)
    }

    override fun toString(): String = "SessionLockOptions(mode=$mode, wait=$wait, heartbeat=$heartbeat)"
}
