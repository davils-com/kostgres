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

package com.davils.kostgres.core.internal.telemetry

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.declare.HistogramBuilder
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.MeasureUnit
import com.davils.kollect.core.meter.ObservationSink
import com.davils.kollect.core.meter.Timer
import com.davils.kollect.core.orThrow

internal class Meters(private val registry: MeterRegistry) {
    val transactions: Family<Counter> = counted(TRANSACTIONS) {
        description = "The transactions of a database, by kind and outcome."
        labelKeys(DATABASE, KIND, OUTCOME)
    }

    val duration: Family<Timer> = timed(DURATION) {
        description = "How long the transactions of a database took, by kind and outcome."
        labelKeys(DATABASE, KIND, OUTCOME)
    }

    val retries: Family<Counter> = counted(RETRIES) {
        description = "The attempts of transactions that were tried again."
        labelKeys(DATABASE)
    }

    val slow: Family<Counter> = counted(SLOW) {
        description = "The transactions that took longer than the slow threshold."
        labelKeys(DATABASE)
    }

    val discarded: Family<Counter> = counted(DISCARDED) {
        description = "The connections that were thrown away instead of being returned to their pool."
        labelKeys(DATABASE, NODE)
    }

    val borrowWait: Family<Timer> = timed(BORROW_WAIT) {
        description = "How long calls waited for a connection of a pool."
        labelKeys(DATABASE, NODE)
    }

    val connects: Family<Timer> = timed(CONNECT) {
        description = "How long opening a connection took, with its handshake, by node and outcome."
        labelKeys(DATABASE, NODE, OUTCOME)
    }

    val fallbacks: Family<Counter> = counted(FALLBACKS) {
        description = "The reads that asked for a replica and ran on the primary."
        labelKeys(DATABASE)
    }

    val rotations: Family<Counter> = counted(ROTATIONS) {
        description = "The credentials that were fetched again, by whether the server had refused the old ones."
        labelKeys(DATABASE, REFUSED)
    }

    fun pools(observe: ObservationSink.() -> Unit) {
        observed(POOL, observe) {
            description = "The connections of the pools of a database, by node and state."
            labelKeys(DATABASE, NODE, STATE)
        }
    }

    fun lag(observe: ObservationSink.() -> Unit) {
        observed(LAG, observe) {
            description = "How far every replica lags behind the primary in bytes of the log."
            unit = MeasureUnit.BYTES
            labelKeys(DATABASE, NODE)
        }
    }

    fun delay(observe: ObservationSink.() -> Unit) {
        observed(DELAY, observe) {
            description = "How long ago every replica replayed the last transaction it received."
            unit = MeasureUnit.SECONDS
            labelKeys(DATABASE, NODE)
        }
    }

    private fun counted(name: String, configure: FamilyBuilder.() -> Unit): Family<Counter> {
        val registration = registry.counter(name, configure)
        return registration.orThrow()
    }

    private fun timed(name: String, configure: HistogramBuilder.() -> Unit): Family<Timer> {
        val registration = registry.timer(name, configure)
        return registration.orThrow()
    }

    private fun observed(name: String, observe: ObservationSink.() -> Unit, configure: FamilyBuilder.() -> Unit) {
        val registration = registry.observedGauge(name, configure = configure, observe = observe)
        registration.orThrow()
    }

    companion object {
        const val TRANSACTIONS: String = "kostgres.transactions"
        const val DURATION: String = "kostgres.transaction.duration"
        const val RETRIES: String = "kostgres.transaction.retries"
        const val SLOW: String = "kostgres.transaction.slow"
        const val DISCARDED: String = "kostgres.connections.discarded"
        const val BORROW_WAIT: String = "kostgres.pool.wait"
        const val FALLBACKS: String = "kostgres.read.fallbacks"
        const val ROTATIONS: String = "kostgres.credentials.rotations"
        const val POOL: String = "kostgres.pool.connections"
        const val LAG: String = "kostgres.replica.lag"
        const val DELAY: String = "kostgres.replica.delay"
        const val CONNECT: String = "kostgres.connection.open.duration"
        const val DATABASE: String = "database"
        const val KIND: String = "kind"
        const val OUTCOME: String = "outcome"
        const val NODE: String = "node"
        const val STATE: String = "state"
        const val REFUSED: String = "refused"
    }
}
