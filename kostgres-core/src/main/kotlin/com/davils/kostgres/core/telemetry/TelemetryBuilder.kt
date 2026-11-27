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
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * Decides where a database reports what it does: meters to a kollect registry, spans to a kollect tracer and events to
 * a konfetti bus. Kostgres never logs; `kostgres-kheck` turns its events into logs. Nothing it reports carries a
 * secret, a parameter value, a payload or the text of a server message unless the diagnostics are on.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class TelemetryBuilder internal constructor() : ValidatingBuilder<TelemetryConfiguration>() {
    override val subject: String get() = "telemetry"

    /**
     * The registry the meters of the database are declared in, or `null` for none, the default.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The tracer every transaction starts a client span with; [Tracer.None] by default.
     *
     * @since 1.0.0
     */
    public var tracer: Tracer = Tracer.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The bus the events of the database are published on, under `DatabaseEvent.TOPIC`, or `null` for none, the
     * default.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether every statement gets a span of its own inside the span of its transaction; off by default. A span names
     * the kind of statement and never its text or its parameters.
     *
     * @since 1.0.0
     */
    public var isStatementTraced: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a transaction may take before it is published as slow, or `null` to never publish one, the default.
     *
     * @since 1.0.0
     */
    public var slowTransaction: Duration? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether failures keep the message of the server or the driver, escaped, in their diagnostic; off by default,
     * because such a message may quote the values of a row.
     *
     * @since 1.0.0
     */
    public var isDiagnosticsEnabled: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The clock that decides when credentials expire; the system clock by default.
     *
     * @since 1.0.0
     */
    public var clock: Clock = Clock.System
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The time source of durations, backoffs and the resilience of the database; the monotonic time source by default.
     *
     * @since 1.0.0
     */
    public var timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): TelemetryConfiguration = TelemetryConfiguration(this)
}
