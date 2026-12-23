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

import org.testcontainers.containers.Network

public class Replication private constructor(
    public val primary: PostgresServer,
    public val standby: PostgresServer,
) {
    public fun pause() {
        standby.execute("select pg_wal_replay_pause()")
    }

    public fun resume() {
        standby.execute("select pg_wal_replay_resume()")
    }

    public fun promote() {
        standby.execute("select pg_promote(wait => true)")
    }

    public fun stop() {
        standby.stop()
        primary.stop()
    }

    public companion object {
        private const val PRIMARY_ALIAS: String = "primary"
        private const val STANDBY_READY: String = ".*ready to accept read-only connections.*"

        public fun start(files: Map<String, String>): Replication {
            val network = Network.newNetwork()
            val primary = PostgresServer(files = files, network = network, alias = PRIMARY_ALIAS)
            val standby = PostgresServer(
                files = emptyMap(),
                network = network,
                ready = STANDBY_READY,
                readyTimes = 1,
                command = listOf("bash", "-c", copied()),
                environment = mapOf("PGPASSWORD" to Roles.PASSWORD, "PGSSLMODE" to "require"),
            )
            return Replication(primary, standby)
        }

        private fun copied(): String = listOf(
            "set -e",
            $$"mkdir -p \"$PGDATA\"",
            $$"chown postgres:postgres \"$PGDATA\"",
            $$"chmod 700 \"$PGDATA\"",
            "until gosu postgres pg_basebackup --host=$PRIMARY_ALIAS --username=${Roles.REPLICATOR} " +
                $$"--pgdata=\"$PGDATA\" --write-recovery-conf --wal-method=stream; do sleep 1; done",
            "exec docker-entrypoint.sh postgres",
        ).joinToString(separator = "\n")
    }
}
