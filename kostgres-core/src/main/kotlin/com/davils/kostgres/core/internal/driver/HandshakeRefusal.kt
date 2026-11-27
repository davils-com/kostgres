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
import java.sql.SQLException

internal class HandshakeRefusal(val reason: UnsupportedReason) : SQLException(REFUSED, REJECTED_STATE) {
    private companion object {
        private const val REFUSED: String = "Kostgres refused the server or the role of a new connection"
        private const val REJECTED_STATE: String = "08004"
        private const val serialVersionUID: Long = 1L
    }
}
