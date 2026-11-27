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

package com.davils.kostgres.outbox.internal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.orThrow

internal class OutboxMeters(registry: MeterRegistry) {
    val published: Family<Counter> = counted(registry, PUBLISHED) {
        description = "The messages a relay published."
        labelKeys(DATABASE)
    }

    val failed: Family<Counter> = counted(registry, FAILED) {
        description = "The attempts to publish a message that failed."
        labelKeys(DATABASE)
    }

    val deadLettered: Family<Counter> = counted(registry, DEAD_LETTERED) {
        description = "The messages a relay gave up on after the most attempts."
        labelKeys(DATABASE)
    }

    private fun counted(registry: MeterRegistry, name: String, configure: FamilyBuilder.() -> Unit): Family<Counter> {
        val registration = registry.counter(name, configure)
        return registration.orThrow()
    }

    companion object {
        const val PUBLISHED: String = "kostgres.outbox.published"
        const val FAILED: String = "kostgres.outbox.failed"
        const val DEAD_LETTERED: String = "kostgres.outbox.dead_lettered"
        const val DATABASE: String = "database"
    }
}
