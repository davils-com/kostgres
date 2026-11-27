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
import kotlinx.coroutines.flow.StateFlow

internal class IdlePool : PoolApi {
    override val failures: StateFlow<ConnectFailure> = MutableStateFlow(ConnectFailure.NONE)

    override fun borrow(): DriverOutcome<SessionApi> = error("A routing test never borrows a connection")

    override fun retire() = Unit

    override fun sizes(): PoolSizes = PoolSizes(open = 0, idle = 0)

    override fun close() = Unit
}
