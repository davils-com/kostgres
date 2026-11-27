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

import java.sql.SQLException

internal class StandbyRefusal : SQLException(STANDBY, UNABLE_TO_CONNECT) {
    private companion object {
        private const val STANDBY: String = "The host is a standby, not the primary"
        private const val UNABLE_TO_CONNECT: String = "08001"
        private const val serialVersionUID: Long = 1L
    }
}
