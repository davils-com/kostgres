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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kostgres.core.internal.connector

import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.internal.driver.HandshakeRefusal
import java.sql.Connection
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class Handshake(private val isRoleRestricted: Boolean) {
    private val last = AtomicReference<ServerFacts?>(null)

    val facts: ServerFacts? get() = last.load()

    fun check(connection: Connection) {
        val facts = factsOf(connection)
        val refusal = refusalOf(facts)
        if (refusal != null) throw HandshakeRefusal(refusal)
        last.store(facts)
    }

    fun refusalOf(facts: ServerFacts): UnsupportedReason? {
        if (facts.versionNumber < MINIMUM_VERSION) return UnsupportedReason.ServerVersion
        if (facts.encoding != UTF8) return UnsupportedReason.ServerEncoding
        return UnsupportedReason.PrivilegedRole.takeIf { isRoleRestricted && facts.isPrivileged }
    }

    private fun factsOf(connection: Connection): ServerFacts = connection.createStatement().use { statement ->
        statement.executeQuery(QUESTION).use { rows ->
            rows.next()
            ServerFacts(
                versionNumber = rows.getString(VERSION).toIntOrNull() ?: 0,
                encoding = rows.getString(ENCODING).orEmpty(),
                isPrivileged = rows.getBoolean(PRIVILEGED),
            )
        }
    }

    companion object {
        const val QUESTION: String = "select current_setting('server_version_num') as version, " +
            "current_setting('server_encoding') as encoding, " +
            "coalesce((select rolsuper or rolbypassrls from pg_roles where rolname = current_user), true) " +
            "as privileged"
        const val MINIMUM_VERSION: Int = 180_000
        private const val UTF8: String = "UTF8"
        private const val VERSION: String = "version"
        private const val ENCODING: String = "encoding"
        private const val PRIVILEGED: String = "privileged"
    }
}
