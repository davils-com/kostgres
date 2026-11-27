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

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow

/**
 * One process of many competing for the leadership of an election, held as a session lock of PostgreSQL.
 *
 * The leader holds the lock on a connection of its own and checks that connection every heartbeat; when the
 * connection is lost, the leadership ends, and another process may already lead before this one noticed. Leadership
 * is therefore a lease of one heartbeat: work that must never overlap fences itself, such as with a transaction lock
 * in the transactions it runs.
 *
 * @property election the name of the election.
 * @property isLeading whether this process leads now.
 * @since 1.0.0
 */
public class Leadership internal constructor(
    public val election: String,
    public val isLeading: StateFlow<Boolean>,
    private val job: Job,
) : AutoCloseable {
    /**
     * Leaves the election: a leader releases the lock, and this process never leads again.
     *
     * @since 1.0.0
     */
    override fun close() {
        job.cancel()
    }

    override fun toString(): String = "Leadership(election=$election, isLeading=${isLeading.value})"
}
