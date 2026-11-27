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

import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.internal.connector.ConnectObserver
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.driver.JdbcFailures
import java.sql.SQLException
import kotlin.time.Duration

internal class ConnectionReporter(
    private val telemetry: Telemetry,
    private val classifier: FailureClassifier,
) : ConnectObserver {
    override fun opened(node: String, duration: Duration, version: String) {
        telemetry.opened(node = node, duration = duration, version = version)
    }

    override fun failed(node: String, duration: Duration, cause: SQLException) {
        val failure = classifier.classify(JdbcFailures.of(cause), Phase.Connect)
        telemetry.unopened(node = node, duration = duration, failure = failure)
    }
}
