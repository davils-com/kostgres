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

package com.davils.kostgres.core.fixture

import com.davils.kostgres.core.internal.connector.ConnectFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.pool.PoolApi
import com.davils.kostgres.core.internal.pool.PoolSizes
import com.davils.kostgres.core.internal.session.SessionApi
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

internal class ScriptedPool(private val fresh: () -> SessionApi = { ScriptedSession() }) : PoolApi {
    private val borrows = ConcurrentLinkedQueue<() -> DriverOutcome<SessionApi>>()
    val sessions: MutableList<SessionApi> = mutableListOf()
    val retired: AtomicInteger = AtomicInteger()
    val closed: AtomicInteger = AtomicInteger()

    override val failures: MutableStateFlow<ConnectFailure> = MutableStateFlow(ConnectFailure.NONE)

    fun next(outcome: () -> DriverOutcome<SessionApi>) {
        borrows += outcome
    }

    override fun borrow(): DriverOutcome<SessionApi> {
        val scripted = borrows.poll() ?: { DriverOutcome.Done(fresh()) }
        val outcome = scripted()
        if (outcome is DriverOutcome.Done) synchronized(sessions) { sessions += outcome.value }
        return outcome
    }

    override fun retire() {
        retired.incrementAndGet()
    }

    override fun sizes(): PoolSizes = PoolSizes(open = sessions.size, idle = 0)

    override fun close() {
        closed.incrementAndGet()
    }
}
