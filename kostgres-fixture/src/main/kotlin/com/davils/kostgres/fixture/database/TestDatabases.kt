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

package com.davils.kostgres.fixture.database

import com.davils.konnect.core.port.Port
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.postgres
import com.davils.kostgres.fixture.server.PostgresServer
import com.davils.kostgres.fixture.server.Roles
import com.davils.kostgres.testing.pki.TestPki
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

public object TestDatabases {
    public const val APPLICATION: String = "kostgres-integration"

    public fun secured(
        scope: CoroutineScope,
        server: PostgresServer,
        database: String,
        context: TlsContext = TestPki.shared.context(),
        configure: DatabaseBuilder.() -> Unit = {},
    ): Database = postgres(scope, Dispatchers.IO) {
        applicationName = APPLICATION
        endpoint {
            host = TestPki.HOST
            port = Port(server.port)
            this.database = database
        }
        tls { this.context = context }
        credentials(Roles.APPLICATION, SecretText.of(Roles.PASSWORD))
        configure()
    }

    public fun plain(
        scope: CoroutineScope,
        server: PostgresServer,
        database: String,
        configure: DatabaseBuilder.() -> Unit = {},
    ): Database = postgres(scope, Dispatchers.IO) {
        applicationName = APPLICATION
        endpoint {
            host = server.host
            port = Port(server.port)
            this.database = database
        }
        tls { isDisabled = true }
        isPlaintextPasswordAllowed = true
        credentials(Roles.APPLICATION, SecretText.of(Roles.PASSWORD))
        configure()
    }
}
