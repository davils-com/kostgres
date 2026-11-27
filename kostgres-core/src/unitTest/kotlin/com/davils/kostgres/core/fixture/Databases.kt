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

import com.davils.kostgres.core.Database
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.postgres
import com.davils.krypt.core.SecretText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher

internal suspend fun unopened(
    scope: CoroutineScope,
    configure: DatabaseBuilder.() -> Unit = {},
    block: suspend (Database) -> Unit,
) {
    val database = postgres(scope, StandardTestDispatcher()) {
        applicationName = "unit"
        endpoint { database = DATABASE }
        tls { isDisabled = true }
        isPlaintextPasswordAllowed = true
        credentials(USER, SecretText.of(PASSWORD))
        configure()
    }
    try {
        block(database)
    } finally {
        database.close()
    }
}
