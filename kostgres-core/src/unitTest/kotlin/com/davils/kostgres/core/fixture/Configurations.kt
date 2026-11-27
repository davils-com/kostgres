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

import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.DatabaseConfiguration
import com.davils.kostgres.core.tls.TlsBuilder
import com.davils.krypt.core.SecretText

internal const val USER: String = "app"
internal const val PASSWORD: String = "s3cret-password"
internal const val DATABASE: String = "orders"

internal fun configured(configure: DatabaseBuilder.() -> Unit = {}): DatabaseConfiguration =
    built(isTls = true, configure = configure)

internal fun plaintext(configure: DatabaseBuilder.() -> Unit = {}): DatabaseConfiguration = built(isTls = false) {
    isPlaintextPasswordAllowed = true
    configure()
}

private fun built(isTls: Boolean, configure: DatabaseBuilder.() -> Unit): DatabaseConfiguration {
    val builder = DatabaseBuilder()
    builder.applicationName = "unit"
    builder.endpoint { database = DATABASE }
    builder.tls { transport(isTls) }
    builder.credentials(USER, SecretText.of(PASSWORD))
    builder.configure()
    return builder.build()
}

private fun TlsBuilder.transport(isTls: Boolean) {
    if (isTls) {
        context = TlsContexts.client
        return
    }
    isDisabled = true
}
