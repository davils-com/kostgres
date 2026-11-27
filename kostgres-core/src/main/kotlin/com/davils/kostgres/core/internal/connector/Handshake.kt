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
import com.davils.kostgres.core.internal.driver.StandbyRefusal
import java.sql.Connection
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class Handshake(private val isRoleRestricted: Boolean, private val isWritable: Boolean) {
    private val last = AtomicReference<ServerFacts?>(null)

    val facts: ServerFacts? get() = last.load()

    fun check(connection: Connection) {
        val facts = factsOf(connection)
        if (isWritable && facts.isInRecovery) throw StandbyRefusal()
        val refusal = refusalOf(facts)
        if (refusal != null) throw HandshakeRefusal(refusal)
        last.store(facts)
    }

    fun refusalOf(facts: ServerFacts): UnsupportedReason? {
        val checks = listOf(
            UnsupportedReason.ServerVersion to (facts.versionNumber < MINIMUM_VERSION),
            UnsupportedReason.ServerEncoding to (facts.encoding != UTF8),
            UnsupportedReason.NonStandardStrings to !facts.isStandardStrings,
            UnsupportedReason.PrivilegedRole to (isRoleRestricted && facts.isPrivileged),
            UnsupportedReason.ReadOnlyPrimary to (isWritable && facts.isReadOnly),
        )
        val failed = checks.firstOrNull { (_, isFailed) -> isFailed }
        return failed?.first
    }

    private fun factsOf(connection: Connection): ServerFacts = connection.createStatement().use { statement ->
        statement.executeQuery(QUESTION).use { rows ->
            rows.next()
            ServerFacts(
                versionNumber = rows.getString(VERSION).toIntOrNull() ?: 0,
                encoding = rows.getString(ENCODING).orEmpty(),
                isStandardStrings = rows.getBoolean(STANDARD_STRINGS),
                isPrivileged = rows.getBoolean(PRIVILEGED),
                isReadOnly = rows.getBoolean(READ_ONLY),
                isInRecovery = rows.getBoolean(RECOVERY),
            )
        }
    }

    companion object {
        const val QUESTION: String = "select pg_catalog.current_setting('server_version_num') as version, " +
            "pg_catalog.current_setting('server_encoding') as encoding, " +
            "pg_catalog.current_setting('standard_conforming_strings') operator(pg_catalog.=) 'on' " +
            "as standard_strings, " +
            "exists (select from pg_catalog.pg_roles as candidate " +
            "where (candidate.rolsuper or candidate.rolbypassrls) " +
            "and (pg_catalog.pg_has_role(current_user, candidate.oid, 'SET') " +
            "or pg_catalog.pg_has_role(session_user, candidate.oid, 'SET'))) as privileged, " +
            "pg_catalog.current_setting('default_transaction_read_only') operator(pg_catalog.=) 'on' as read_only, " +
            "pg_catalog.pg_is_in_recovery() as recovery"
        const val MINIMUM_VERSION: Int = 180_000
        private const val UTF8: String = "UTF8"
        private const val VERSION: String = "version"
        private const val ENCODING: String = "encoding"
        private const val STANDARD_STRINGS: String = "standard_strings"
        private const val PRIVILEGED: String = "privileged"
        private const val READ_ONLY: String = "read_only"
        private const val RECOVERY: String = "recovery"
    }
}
