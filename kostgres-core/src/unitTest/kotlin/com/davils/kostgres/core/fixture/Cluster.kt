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

import com.davils.kore.core.size.bytes
import com.davils.kostgres.core.internal.node.Node
import com.davils.kostgres.core.internal.node.NodeNames
import com.davils.kostgres.core.internal.node.NodeStatus
import com.davils.kostgres.core.internal.node.Router
import com.davils.kostgres.core.internal.telemetry.Telemetry
import com.davils.kostgres.core.replica.ReplicaBuilder
import kotlin.time.Duration.Companion.seconds

internal class Cluster(statuses: List<NodeStatus>, maxLag: Long, configure: ReplicaBuilder.() -> Unit = {}) {
    val primary: Node = nodeOf("primary", isPrimary = true)
    val replicas: List<Node> = statuses.mapIndexed { index, status -> nodeOf(NodeNames.replica(index), false, status) }
    private val configuration = configured {
        replicas {
            statuses.indices.forEach { index -> replica("replica-$index.internal") }
            this.maxLag = maxLag.bytes
            maxDelay = 2.seconds
            configure()
        }
    }
    val router: Router = Router(
        primary = primary,
        replicas = replicas,
        configuration = configuration.replicas,
        telemetry = Telemetry("orders", configuration.telemetry, "db"),
    )
}
