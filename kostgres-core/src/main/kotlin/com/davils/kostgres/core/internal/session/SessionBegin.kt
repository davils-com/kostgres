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

import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.transaction.Isolation

internal class SessionBegin(
    val isolation: Isolation,
    val isReadOnly: Boolean,
    val settings: Map<String, String>,
    val schema: Identifier? = null,
) {
    val sql: String
        get() {
            val transaction = "set transaction isolation level ${isolation.sql} ${accessOf(isReadOnly)}"
            val selected = settings.keys.map { SETTING } + listOfNotNull(schema?.let { EXISTING })
            if (selected.isEmpty()) return transaction
            return "$transaction; select " + selected.joinToString()
        }

    val parameters: List<String>
        get() = settings.flatMap { (name, value) -> listOf(name, value) } + listOfNotNull(schema?.quoted)

    private fun accessOf(isReadOnly: Boolean): String {
        if (isReadOnly) return READ_ONLY
        return READ_WRITE
    }

    private companion object {
        private const val READ_ONLY: String = "read only"
        private const val READ_WRITE: String = "read write"
        private const val SETTING: String = "pg_catalog.set_config(?, ?, true)"
        private const val EXISTING: String = "?::pg_catalog.regnamespace"
    }
}
