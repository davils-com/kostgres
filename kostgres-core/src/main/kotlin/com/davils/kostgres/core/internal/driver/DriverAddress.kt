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

import com.davils.kostgres.core.endpoint.ServerAddress
import org.postgresql.util.HostSpec

internal class DriverAddress(addresses: List<ServerAddress>, database: String) {
    val hosts: List<HostSpec> = addresses.map { address -> HostSpec(address.host.authority, address.port.value) }

    val url: String = SCHEME + addresses.joinToString(SEPARATOR) { address -> address.toString() } + PATH + database

    val properties: Map<String, String> = mapOf(
        HOST to addresses.joinToString(SEPARATOR) { address -> address.host.authority },
        PORT to addresses.joinToString(SEPARATOR) { address -> address.port.value.toString() },
        DATABASE to database,
    )

    private companion object {
        private const val SCHEME: String = "jdbc:postgresql://"
        private const val PATH: String = "/"
        private const val SEPARATOR: String = ","
        private const val HOST: String = "PGHOST"
        private const val PORT: String = "PGPORT"
        private const val DATABASE: String = "PGDBNAME"
    }
}
