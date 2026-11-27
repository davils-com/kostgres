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
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.MeasureUnit
import com.davils.kollect.core.meter.ObservationSink
import com.davils.kollect.core.meter.Timer
import com.davils.kollect.core.orThrow

internal class Meters(private val registry: MeterRegistry) {
    val transactions: Family<Counter> = registry
        .counter(TRANSACTIONS) {
            description = "The transactions of a database, by kind and outcome."
            labelKeys(DATABASE, KIND, OUTCOME)
        }.orThrow()

    val duration: Family<Timer> = registry
        .timer(DURATION) {
            description = "How long the transactions of a database took, by kind and outcome."
            labelKeys(DATABASE, KIND, OUTCOME)
        }.orThrow()

    val retries: Family<Counter> = registry
        .counter(RETRIES) {
            description = "The attempts of transactions that were tried again."
            labelKeys(DATABASE)
        }.orThrow()

    val slow: Family<Counter> = registry
        .counter(SLOW) {
            description = "The transactions that took longer than the slow threshold."
            labelKeys(DATABASE)
        }.orThrow()

    val discarded: Family<Counter> = registry
        .counter(DISCARDED) {
            description = "The connections that were thrown away instead of being returned to their pool."
            labelKeys(DATABASE, NODE)
        }.orThrow()

    val borrowWait: Family<Timer> = registry
        .timer(BORROW_WAIT) {
            description = "How long calls waited for a connection of a pool."
            labelKeys(DATABASE, NODE)
        }.orThrow()

    val fallbacks: Family<Counter> = registry
        .counter(FALLBACKS) {
            description = "The reads that asked for a replica and ran on the primary."
            labelKeys(DATABASE)
        }.orThrow()

    val rotations: Family<Counter> = registry
        .counter(ROTATIONS) {
            description = "The credentials that were fetched again, by whether the server had refused the old ones."
            labelKeys(DATABASE, REFUSED)
        }.orThrow()

    fun pools(observe: ObservationSink.() -> Unit) {
        registry
            .observedGauge(POOL, configure = {
                description = "The connections of the pools of a database, by node and state."
                labelKeys(DATABASE, NODE, STATE)
            }, observe = observe)
            .orThrow()
    }

    fun lag(observe: ObservationSink.() -> Unit) {
        registry
            .observedGauge(LAG, configure = {
                description = "How far every replica lags behind the primary in bytes of the log."
                unit = MeasureUnit.BYTES
                labelKeys(DATABASE, NODE)
            }, observe = observe)
            .orThrow()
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
        const val DATABASE: String = "database"
        const val KIND: String = "kind"
        const val OUTCOME: String = "outcome"
        const val NODE: String = "node"
        const val STATE: String = "state"
        const val REFUSED: String = "refused"
    }
}
