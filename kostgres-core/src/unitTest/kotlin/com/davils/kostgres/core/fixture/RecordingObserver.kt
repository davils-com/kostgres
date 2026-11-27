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

package com.davils.kostgres.core.fixture

import com.davils.kostgres.core.internal.connector.ConnectObserver
import java.sql.SQLException
import kotlin.time.Duration

internal class RecordingObserver : ConnectObserver {
    val versions: MutableList<String> = mutableListOf()
    val failures: MutableList<String> = mutableListOf()

    override fun opened(node: String, duration: Duration, version: String) {
        versions += version
    }

    override fun failed(node: String, duration: Duration, cause: SQLException) {
        failures += cause.sqlState
    }
}
