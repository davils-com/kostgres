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

package com.davils.kostgres.core.internal.node

import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.internal.pool.ConnectionPool
import com.davils.kostgres.core.internal.pool.PoolBorrow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Duration

internal class Node(val name: String, val pool: ConnectionPool, val isPrimary: Boolean, initial: NodeStatus) {
    private val mutableStatus = MutableStateFlow(initial)

    val status: StateFlow<NodeStatus> = mutableStatus.asStateFlow()

    val isReachable: Boolean get() = mutableStatus.value.isReachable

    suspend fun borrow(limit: Duration? = null): PoolBorrow {
        val borrow = pool.borrow(limit)
        val isLost = borrow is PoolBorrow.Refused && isLostBy(borrow.failure)
        val isReached = borrow is PoolBorrow.Borrowed
        if (isLost || isReached) mutableStatus.update { status -> status.reachable(isReached) }
        return borrow
    }

    fun suspect() {
        mutableStatus.update { status -> status.reachable(false) }
    }

    fun report(status: NodeStatus) {
        mutableStatus.value = status
    }

    override fun toString(): String = "Node($name, ${mutableStatus.value})"

    private fun isLostBy(failure: DatabaseFailure): Boolean =
        failure is DatabaseFailure.Connection || failure is DatabaseFailure.Tls
}
