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

import com.davils.kostgres.core.Database
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.internal.connector.ConnectorApi
import com.davils.kostgres.core.internal.connector.Handshake
import com.davils.kostgres.core.internal.wiring.DatabaseSeams
import com.davils.kostgres.core.replica.ReplicaBuilder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

internal suspend fun scripted(
    scope: CoroutineScope,
    primary: ScriptedPool = ScriptedPool(),
    replicas: List<ScriptedPool> = emptyList(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    replicaOptions: ReplicaBuilder.() -> Unit = {},
    connector: ConnectorApi = RefusingConnector,
    configure: DatabaseBuilder.() -> Unit = {},
    block: suspend (Database) -> Unit,
) {
    val configuration = plaintext {
        if (replicas.isNotEmpty()) {
            replicas {
                replicas.indices.forEach { index -> replica("replica-$index.internal") }
                replicaOptions()
            }
        }
        configure()
    }
    val seams = DatabaseSeams(
        primary = primary,
        replicas = replicas,
        handshake = Handshake(isRoleRestricted = false, isWritable = true),
        connector = connector,
    )
    val database = Database(
        configuration = configuration,
        parent = scope,
        dispatcher = dispatcher,
        seamsOf = { _, _, _ -> seams },
    )
    try {
        block(database)
    } finally {
        database.close()
    }
}
