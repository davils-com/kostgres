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

package com.davils.kostgres.core.telemetry

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.trace.Tracer
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.internal.validation.positive
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * The telemetry as [TelemetryBuilder] describes it.
 *
 * @since 1.0.0
 */
public class TelemetryConfiguration internal constructor(builder: TelemetryBuilder) : Validatable {
    /**
     * The registry the meters of the database are declared in, or `null` for none, the default.
     *
     * @since 1.0.0
     */
    public val meters: MeterRegistry? = builder.meters

    /**
     * The tracer every transaction starts a client span with; [Tracer.None] by default.
     *
     * @since 1.0.0
     */
    public val tracer: Tracer = builder.tracer

    /**
     * The bus the events of the database are published on, under `DatabaseEvent.TOPIC`, or `null` for none, the
     * default.
     *
     * @since 1.0.0
     */
    public val events: EventBus? = builder.events

    /**
     * Whether every statement gets a span of its own inside the span of its transaction; off by default. A span names
     * the kind of statement and never its text or its parameters.
     *
     * @since 1.0.0
     */
    public val isStatementTraced: Boolean = builder.isStatementTraced

    /**
     * How long a transaction may take before it is published as slow, or `null` to never publish one, the default.
     *
     * @since 1.0.0
     */
    public val slowTransaction: Duration? = builder.slowTransaction

    /**
     * Whether failures keep the message of the server or the driver, escaped, in their diagnostic; off by default,
     * because such a message may quote the values of a row.
     *
     * @since 1.0.0
     */
    public val isDiagnosticsEnabled: Boolean = builder.isDiagnosticsEnabled

    /**
     * The clock that decides when credentials expire; the system clock by default.
     *
     * @since 1.0.0
     */
    public val clock: Clock = builder.clock

    /**
     * The time source of durations, backoffs and the resilience of the database; the monotonic time source by default.
     *
     * @since 1.0.0
     */
    public val timeSource: TimeSource.WithComparableMarks = builder.timeSource

    override fun ValidationScope.validate() {
        val slow = slowTransaction ?: return
        positive(::slowTransaction, slow)
    }

    override fun toString(): String = "TelemetryConfiguration(meters=${meters != null}, events=${events != null}, " +
        "isStatementTraced=$isStatementTraced, isDiagnosticsEnabled=$isDiagnosticsEnabled)"
}
