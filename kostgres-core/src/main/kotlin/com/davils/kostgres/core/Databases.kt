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

package com.davils.kostgres.core

import com.davils.kostgres.core.internal.connector.ConnectObserver
import com.davils.kostgres.core.internal.credentials.CredentialsCache
import com.davils.kostgres.core.internal.pool.PoolScheduler
import com.davils.kostgres.core.internal.wiring.DatabaseWiring
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Builds a database from its description. Nothing is opened yet: the pools open their connections on demand, and
 * [Database.connect] reaches and checks the primary once at startup.
 *
 * Every coroutine of the database runs in a child of [scope], such as the check of its replicas and its leader
 * elections, and every blocking call of the driver runs on [dispatcher], such as `Dispatchers.IO`. Closing the
 * database ends them; cancelling [scope] ends them as well.
 *
 * Nothing is read from the file system: the driver gets every property that would make it read a file, and the pools
 * are configured in code. A JVM whose system property `hikaricp.configurationFile` is set would make HikariCP read a
 * file, so the database refuses to start there.
 *
 * @param scope the scope the coroutines of the database run in.
 * @param dispatcher the dispatcher the blocking calls of the driver run on.
 * @param configure describes the database.
 * @return the database.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid, with every
 *   problem under the path of its option.
 * @throws IllegalStateException if the system property `hikaricp.configurationFile` is set.
 * @since 1.0.0
 */
public fun postgres(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    configure: DatabaseBuilder.() -> Unit,
): Database {
    val builder = DatabaseBuilder()
    builder.configure()
    val configuration = builder.build()
    val seams = { credentials: CredentialsCache, scheduler: PoolScheduler, observer: ConnectObserver ->
        DatabaseWiring.seams(
            configuration = configuration,
            credentials = credentials,
            scheduler = scheduler,
            observer = observer,
        )
    }
    return Database(configuration = configuration, parent = scope, dispatcher = dispatcher, seamsOf = seams)
}
