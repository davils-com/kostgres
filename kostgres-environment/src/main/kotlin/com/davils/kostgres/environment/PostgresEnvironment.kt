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

package com.davils.kostgres.environment

import com.davils.knot.environment.schema.EnvironmentSchema
import com.davils.knot.environment.schema.Setting
import com.davils.konnect.core.port.Port
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val DISABLE: String = "disable"
private const val VERIFY_FULL: String = "verify-full"

/**
 * The standard variables of libpq that describe a database, as a schema of Knot. Only variables that hold a value
 * are read: `PGPASSFILE`, `PGSERVICEFILE`, `PGSERVICE`, `PGSSLROOTCERT`, `PGSSLCERT`, `PGSSLKEY` and every other
 * variable that points at a file are never read, since Kostgres reads nothing from the file system; TLS material comes
 * from the TLS context in code.
 *
 * @since 1.0.0
 */
public object PostgresEnvironment : EnvironmentSchema() {
    /**
     * `PGHOST`: the hosts, separated by commas; the first is the primary, the others are tried after it. A path of a
     * Unix socket is refused. `localhost` by default.
     *
     * @since 1.0.0
     */
    public val host: Setting<List<String>> = list("PGHOST") {
        description = "The hosts of the database, the first one being the primary."
        accept("must name hosts, not a Unix socket") { hosts -> hosts.none { host -> host.startsWith('/') } }
    }

    /**
     * `PGPORT`: the port of every host, or one port for all of them; 5432 by default.
     *
     * @since 1.0.0
     */
    public val port: Setting<List<String>> = list("PGPORT") {
        description = "The ports of the hosts, or one port for all of them."
        accept("must hold ports from 1 to 65535") { ports -> ports.all { port -> Port.parseOrNull(port) != null } }
    }

    /**
     * `PGDATABASE`: the name of the database.
     *
     * @since 1.0.0
     */
    public val database: Setting<String> = string("PGDATABASE") {
        description = "The name of the database."
        required()
    }

    /**
     * `PGUSER`: the role to log in as.
     *
     * @since 1.0.0
     */
    public val user: Setting<String> = string("PGUSER") {
        description = "The role to log in as."
        required()
    }

    /**
     * `PGPASSWORD`: the password of the role, a secret; none by default, for a login with a client certificate.
     *
     * @since 1.0.0
     */
    public val password: Setting<String> = string("PGPASSWORD") {
        description = "The password of the role."
        secret()
    }

    /**
     * `PGSSLMODE`: `verify-full`, the default, or `disable` to turn TLS off. Every mode in between is refused, since
     * Kostgres always verifies the certificate of the server and its name.
     *
     * @since 1.0.0
     */
    public val sslMode: Setting<String> = string("PGSSLMODE") {
        description = "Whether TLS is on, which always verifies the server, or off."
        default = VERIFY_FULL
        accept("must be verify-full, or disable to turn TLS off") { mode -> mode == VERIFY_FULL || mode == DISABLE }
    }

    /**
     * `PGSSLNEGOTIATION`: `postgres`, the default, or `direct` for TLS before the first message of the protocol.
     *
     * @since 1.0.0
     */
    public val sslNegotiation: Setting<String> = choice("PGSSLNEGOTIATION", "postgres", "direct") {
        description = "How TLS is negotiated."
    }

    /**
     * `PGCHANNELBINDING`: `disable`, `prefer`, the default, or `require`.
     *
     * @since 1.0.0
     */
    public val channelBinding: Setting<String> = choice("PGCHANNELBINDING", DISABLE, "prefer", "require") {
        description = "Whether SCRAM binds the login to the TLS channel."
    }

    /**
     * `PGAPPNAME`: the application name the server shows for the sessions.
     *
     * @since 1.0.0
     */
    public val applicationName: Setting<String> = string("PGAPPNAME") {
        description = "The application name of the sessions."
    }

    /**
     * `PGCONNECT_TIMEOUT`: how long opening a connection may take, from 1 second to 1 hour, such as `10s` or `10`
     * seconds as libpq reads it.
     *
     * @since 1.0.0
     */
    public val connectTimeout: Setting<Duration> = duration("PGCONNECT_TIMEOUT", min = 1.seconds, max = 1.hours) {
        description = "How long opening a connection may take."
    }

    internal const val DISABLED: String = DISABLE
}
