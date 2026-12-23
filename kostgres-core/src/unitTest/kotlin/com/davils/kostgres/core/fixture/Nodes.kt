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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.core.fixture

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.internal.credentials.CredentialsCache
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.node.Node
import com.davils.kostgres.core.internal.node.NodeStatus
import com.davils.kostgres.core.internal.pool.ConnectionPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal fun nodeOf(name: String, isPrimary: Boolean, status: NodeStatus = NodeStatus()): Node {
    val pool = ConnectionPool(
        configuration = configured().pool,
        api = IdlePool(),
        credentials = CredentialsCache(
            provider = CredentialsProvider.of(USER, null),
            refreshAhead = 1.seconds,
            clock = Clock.System,
            loop = quietLoop(),
            onRotated = {},
        ),
        dispatcher = StandardTestDispatcher(),
        scope = CoroutineScope(Job()),
        timeSource = TimeSource.Monotonic,
        classifier = FailureClassifier(isDiagnosticsEnabled = false, socketTimeout = 10.seconds),
    )
    return Node(name = name, pool = pool, isPrimary = isPrimary, initial = status)
}
