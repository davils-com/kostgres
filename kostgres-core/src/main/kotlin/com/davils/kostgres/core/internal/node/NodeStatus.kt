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

import com.davils.kostgres.core.replica.Position
import kotlin.time.Duration
import kotlin.time.TimeMark

internal class NodeStatus(
    val isReachable: Boolean = true,
    val isReplica: Boolean = false,
    val replayed: Position? = null,
    val lag: Long? = null,
    val delay: Duration? = null,
    val isChecked: Boolean = false,
    val checkedAt: TimeMark? = null,
) {
    fun reachable(isReachable: Boolean): NodeStatus = NodeStatus(
        isReachable = isReachable,
        isReplica = isReplica,
        replayed = replayed,
        lag = lag,
        delay = delay,
        isChecked = isChecked,
        checkedAt = checkedAt,
    )

    override fun toString(): String = "NodeStatus(isReachable=$isReachable, isReplica=$isReplica, " +
        "replayed=${replayed ?: NONE}, lag=${lag ?: NONE}, delay=${delay ?: NONE}, isChecked=$isChecked)"

    private companion object {
        private const val NONE: String = "unknown"
    }
}
