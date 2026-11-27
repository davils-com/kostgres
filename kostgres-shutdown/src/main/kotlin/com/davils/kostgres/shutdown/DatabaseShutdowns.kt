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

package com.davils.kostgres.shutdown

import com.davils.knot.shutdown.ShutdownPhase
import com.davils.knot.shutdown.ShutdownPlanBuilder
import com.davils.kostgres.core.Database
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_NAME: String = "postgres"
private const val DRAIN_SUFFIX: String = "-drain"
private const val CLOSE_SUFFIX: String = "-close"
private val margin: Duration = 1.seconds

/**
 * Declares the tasks that drain [database] and then close it in [ShutdownPhase.Release], once the components that
 * use it stopped in the phases before.
 *
 * The drain task waits until every connection was returned to its pool, at most [drainTimeout] and never longer than
 * its budget leaves, less a second; it fails when connections are still in use by then. The close task runs after
 * it however it ended, so the database is closed in any case and every call after it fails with `Closed`.
 *
 * @receiver the plan of the shutdown.
 * @param database the database.
 * @param drainTimeout how long the database may drain; 30 seconds by default.
 * @param name the prefix of the names of the two tasks, `<name>-drain` and `<name>-close`.
 * @since 1.0.0
 */
public fun ShutdownPlanBuilder<*>.postgres(
    database: Database,
    drainTimeout: Duration = 30.seconds,
    name: String = DEFAULT_NAME,
) {
    val drain = name + DRAIN_SUFFIX
    release {
        task(drain) {
            timeout = drainTimeout + margin
            action {
                val budget = minOf(a = drainTimeout, b = remaining - margin).coerceAtLeast(Duration.ZERO)
                check(database.drain(budget)) { "Connections of the database were still in use after $budget" }
            }
        }
        task(name + CLOSE_SUFFIX) {
            after(drain)
            action { database.close() }
        }
    }
}
