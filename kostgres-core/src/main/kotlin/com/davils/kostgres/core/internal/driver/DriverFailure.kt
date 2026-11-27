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

package com.davils.kostgres.core.internal.driver

import com.davils.kostgres.core.failure.UnsupportedReason

internal sealed interface DriverFailure {
    class Answered(
        val state: String,
        val constraint: String? = null,
        val table: String? = null,
        val column: String? = null,
        val reason: String? = null,
    ) : DriverFailure

    class Broken(val reason: String?) : DriverFailure

    class TimedOut(val reason: String?) : DriverFailure

    class Insecure(val reason: String?) : DriverFailure

    class Refused(val reason: UnsupportedReason) : DriverFailure
}
