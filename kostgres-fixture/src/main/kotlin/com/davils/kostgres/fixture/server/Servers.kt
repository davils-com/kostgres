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

package com.davils.kostgres.fixture.server

import com.davils.kostgres.testing.pki.TestPki

public object Servers {
    private const val SCRIPTS: String = "/docker-entrypoint-initdb.d"
    private const val SOURCE: String = "/tls"
    private const val ROLES_SCRIPT: String = "$SCRIPTS/20-roles.sql"

    private const val CLASSICAL_GROUPS: String = "X25519:prime256v1"
    private const val HYBRID_GROUPS: String = "X25519MLKEM768:$CLASSICAL_GROUPS"

    public val plain: PostgresServer by lazy { PostgresServer(mapOf(ROLES_SCRIPT to Roles.script)) }

    public val secured: PostgresServer by lazy { PostgresServer(securedFiles()) }

    public val classical: PostgresServer by lazy { PostgresServer(securedFiles(CLASSICAL_GROUPS)) }

    public val replicated: Replication by lazy { Replication.start(securedFiles()) }

    private fun hardening(groups: String): String = Roles.lines(
        $$"install -m 600 $$SOURCE/server.key \"$PGDATA/server.key\"",
        $$"install -m 644 $$SOURCE/server.crt \"$PGDATA/server.crt\"",
        $$"install -m 644 $$SOURCE/ca.crt \"$PGDATA/ca.crt\"",
        $$"cat >> \"$PGDATA/postgresql.conf\" <<'CONFIGURATION'",
        "ssl = on",
        "ssl_cert_file = 'server.crt'",
        "ssl_key_file = 'server.key'",
        "ssl_ca_file = 'ca.crt'",
        "ssl_min_protocol_version = 'TLSv1.3'",
        "ssl_groups = '$groups'",
        "password_encryption = scram-sha-256",
        "CONFIGURATION",
        $$"cat > \"$PGDATA/pg_hba.conf\" <<'ACCESS'",
        "local all all trust",
        "hostssl all ${Roles.CERTIFIED} all cert",
        "hostssl replication ${Roles.REPLICATOR} all scram-sha-256",
        "hostssl all all all scram-sha-256",
        "hostnossl all all all reject",
        "ACCESS",
    )

    private fun securedFiles(groups: String = HYBRID_GROUPS): Map<String, String> {
        val material = TestPki.shared.server
        return mapOf(
            "$SOURCE/server.crt" to material.chain,
            "$SOURCE/server.key" to material.key,
            "$SOURCE/ca.crt" to material.authority,
            "$SCRIPTS/10-tls.sh" to hardening(groups),
            ROLES_SCRIPT to Roles.script,
        )
    }
}
