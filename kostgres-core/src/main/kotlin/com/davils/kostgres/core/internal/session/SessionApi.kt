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

package com.davils.kostgres.core.internal.session

import com.davils.kostgres.core.internal.driver.DriverOutcome
import java.sql.Connection

internal interface SessionApi {
    fun begin(begin: SessionBegin): DriverOutcome<Unit>

    fun settings(settings: Map<String, String>): DriverOutcome<Unit>

    fun <T> run(block: (Connection) -> T): DriverOutcome<T>

    fun commit(): DriverOutcome<Unit>

    fun rollback(): DriverOutcome<Unit>

    fun cancel()

    fun abort()

    fun discard()

    fun close()
}
