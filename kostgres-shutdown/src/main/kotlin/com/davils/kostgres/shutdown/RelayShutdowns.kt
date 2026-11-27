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
import com.davils.kostgres.outbox.Relay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_NAME: String = "outbox-relay"
private val margin: Duration = 1.seconds

/**
 * Declares the task that stops [relay] in [ShutdownPhase.Stop]: the relay claims nothing more and settles what it
 * claimed, at most [stopTimeout] and never longer than the budget of the task leaves, less a second. A relay that
 * takes longer is cancelled and the task fails; the messages it did not settle are claimed again once their leases
 * ran out. Needs `kostgres-outbox` on the class path.
 *
 * @receiver the plan of the shutdown.
 * @param relay the relay.
 * @param stopTimeout how long the relay may take to settle its batch; 10 seconds by default.
 * @param name the name of the task.
 * @since 1.0.0
 */
public fun ShutdownPlanBuilder<*>.relay(relay: Relay, stopTimeout: Duration = 10.seconds, name: String = DEFAULT_NAME) {
    stop {
        task(name) {
            timeout = stopTimeout + margin
            action {
                val budget = minOf(a = stopTimeout, b = remaining - margin).coerceAtLeast(Duration.ZERO)
                check(relay.stop(budget)) { "The relay did not settle its batch within $budget" }
            }
        }
    }
}
