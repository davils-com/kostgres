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
import com.davils.kostgres.notification.Notifier

private const val DEFAULT_NAME: String = "postgres-notifier"

/**
 * Declares the task that closes [notifier] in [ShutdownPhase.Stop]: its listener releases its connection and every
 * subscription ends. Needs `kostgres-notification` on the class path.
 *
 * @receiver the plan of the shutdown.
 * @param notifier the notifier.
 * @param name the name of the task.
 * @since 1.0.0
 */
public fun ShutdownPlanBuilder<*>.notifier(notifier: Notifier, name: String = DEFAULT_NAME) {
    stop { closing(name = name, resource = notifier) }
}
