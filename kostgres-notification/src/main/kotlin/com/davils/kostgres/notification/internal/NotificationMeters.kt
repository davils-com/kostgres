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

package com.davils.kostgres.notification.internal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.orThrow

internal class NotificationMeters(registry: MeterRegistry) {
    val delivered: Family<Counter> = counted(registry, DELIVERED) {
        description = "The notifications a subscription received."
        labelKeys(DATABASE)
    }

    val dropped: Family<Counter> = counted(registry, DROPPED) {
        description = "The notifications dropped for a subscription that did not keep up."
        labelKeys(DATABASE)
    }

    val reconnects: Family<Counter> = counted(registry, RECONNECTS) {
        description = "The times the listener lost its connection and opened a new one."
        labelKeys(DATABASE)
    }

    private fun counted(registry: MeterRegistry, name: String, configure: FamilyBuilder.() -> Unit): Family<Counter> {
        val registration = registry.counter(name, configure)
        return registration.orThrow()
    }

    companion object {
        const val DELIVERED: String = "kostgres.notifications.delivered"
        const val DROPPED: String = "kostgres.notifications.dropped"
        const val RECONNECTS: String = "kostgres.notifications.reconnects"
        const val DATABASE: String = "database"
    }
}
