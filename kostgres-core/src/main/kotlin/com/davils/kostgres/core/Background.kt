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

import com.davils.knot.failure.FailureHandler
import com.davils.knot.failure.FailureOrigin
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.error

/**
 * What the loops of a database that run in the background report to, for the modules of Kostgres that run such loops
 * themselves, such as the listener of notifications or the relay of the outbox. Neither the logger nor the failure
 * handler of the application can fail a loop: whatever they throw is contained.
 *
 * @since 2.0.0
 */
@DavilsInternal
public class Background internal constructor(
    private val database: String,
    private val logger: Logger,
    private val failures: FailureHandler?,
) {
    /**
     * Creates the reports of a loop of this database.
     *
     * @param name the name of the loop in lower case with hyphens, such as `replica-monitor`.
     * @return the reports of the loop, for one coroutine.
     * @since 2.0.0
     */
    public fun loop(name: String): BackgroundLoop = BackgroundLoop { cause -> report(name, cause) }

    /**
     * Writes to the logger of an area of Kostgres, such as `kostgres.outbox`.
     *
     * @param area the name of the area, a child of the logger `kostgres`.
     * @param write writes the records.
     * @since 2.0.0
     */
    public fun log(area: String, write: Logger.(database: String) -> Unit) {
        isolated {
            val kostgres = logger.child(KOSTGRES)
            kostgres.child(area).write(database)
        }
    }

    private fun report(loop: String, cause: Throwable) {
        log(AREA) {
            error {
                field(name = "database", value = database)
                field(name = "loop", value = loop)
                field(name = "error", value = cause::class.qualifiedName)
                "a loop of the database failed unexpectedly"
            }
        }
        isolated { failures?.submit(cause, FailureOrigin.Component(kind = ORIGIN_PREFIX + loop, name = database)) }
    }

    private companion object {
        private const val KOSTGRES: String = "kostgres"
        private const val AREA: String = "background"
        private const val ORIGIN_PREFIX: String = "postgres-"
    }
}
