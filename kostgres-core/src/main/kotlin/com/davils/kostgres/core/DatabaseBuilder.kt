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

package com.davils.kostgres.core

import com.davils.knot.failure.FailureHandler
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.Logger
import com.davils.kostgres.core.connection.ConnectionBuilder
import com.davils.kostgres.core.connection.ConnectionConfiguration
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.endpoint.Endpoint
import com.davils.kostgres.core.endpoint.EndpointBuilder
import com.davils.kostgres.core.pool.PoolBuilder
import com.davils.kostgres.core.pool.PoolConfiguration
import com.davils.kostgres.core.replica.ReplicaBuilder
import com.davils.kostgres.core.replica.ReplicaConfiguration
import com.davils.kostgres.core.resilience.ResilienceBuilder
import com.davils.kostgres.core.resilience.ResilienceConfiguration
import com.davils.kostgres.core.telemetry.TelemetryBuilder
import com.davils.kostgres.core.telemetry.TelemetryConfiguration
import com.davils.kostgres.core.tenancy.TenancyBuilder
import com.davils.kostgres.core.tenancy.TenancyConfiguration
import com.davils.kostgres.core.tls.TlsBuilder
import com.davils.kostgres.core.tls.TlsConfiguration
import com.davils.kostgres.core.transaction.TransactionBuilder
import com.davils.kostgres.core.transaction.TransactionDefaults
import com.davils.krypt.core.SecretText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Describes a database: its name, the server, how it logs in and every setting of its connections, pools,
 * transactions, replicas, tenancy, resilience and telemetry. [postgres] builds the database from it.
 *
 * The smallest valid description names the application, the endpoint, the credentials and the TLS context; every
 * other setting has a default fit for production.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class DatabaseBuilder internal constructor() : ValidatingBuilder<DatabaseConfiguration>() {
    override val subject: String get() = "database"

    internal var endpoint: Endpoint? = null
    internal var tls: TlsConfiguration = undeclaredTls()
    internal var isTlsDeclared: Boolean = false
    internal var connection: ConnectionConfiguration = ConnectionBuilder().build()
    internal var pool: PoolConfiguration = PoolBuilder().build()
    internal var transactions: TransactionDefaults = TransactionBuilder().build()
    internal var replicas: ReplicaConfiguration = ReplicaBuilder().build()
    internal var resilience: ResilienceConfiguration = ResilienceBuilder().build()
    internal var tenancy: TenancyConfiguration = TenancyBuilder().build()
    internal var telemetry: TelemetryConfiguration = TelemetryBuilder().build()

    /**
     * The name of the database within the application: lower-case letters, digits and hyphens, at most 64
     * characters; `postgres` by default. It names its pools, its meters, its spans and its events. Databases of one
     * registry need names of their own: under the same name they share their series, and each overwrites the gauges of
     * the others.
     *
     * @since 1.0.0
     */
    public var name: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name every session reports as `application_name`, so the server shows who opened it: one to 63 printable
     * ASCII characters; required.
     *
     * @since 1.0.0
     */
    public var applicationName: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Hands out the credentials of the database; required.
     *
     * @since 1.0.0
     */
    public var credentials: CredentialsProvider? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long before credentials expire the database fetches new ones; one minute by default.
     *
     * @since 1.0.0
     */
    public var credentialsRefresh: Duration = DEFAULT_CREDENTIALS_REFRESH
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a password may be sent while TLS is switched off; off by default, so switching TLS off also needs this
     * to be allowed explicitly.
     *
     * @since 1.0.0
     */
    public var isPlaintextPasswordAllowed: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What stands between the database and PostgreSQL; [Profile.Direct] by default.
     *
     * @since 1.0.0
     */
    public var profile: Profile = Profile.Direct
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Where the database logs what an operator acts on; [Logger.None], which writes nothing, by default. The records
     * go to the children of `kostgres`, such as `kostgres.pool`, need no event bus and carry names, kinds and SQLSTATE
     * codes only, never a secret, a parameter, a payload or the text of the server.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Takes the unexpected failures of the loops that run in the background: the renewal of the credentials, the
     * check of the replicas, elections, notifiers and relays; `null` for none, the default. A loop goes on after such
     * a failure, and one that keeps failing hands it over once. Failures a call returns never go there. The handler
     * gets the original exception, whose message may quote the server; its owner closes it, never the database.
     *
     * @since 2.0.0
     */
    public var failures: FailureHandler? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Logs in as [user] with [password], and never fetches other credentials.
     *
     * @param user the role.
     * @param password the password, or `null` to log in with the client certificate of the TLS context.
     * @throws IllegalArgumentException if [user] is not a valid role.
     * @since 1.0.0
     */
    public fun credentials(user: String, password: SecretText?) {
        credentials = CredentialsProvider.of(user, password)
    }

    /**
     * Names the server; required.
     *
     * @param block describes the endpoint.
     * @since 1.0.0
     */
    public fun endpoint(block: EndpointBuilder.() -> Unit) {
        endpoint = nested(EndpointBuilder(), ::endpoint, block)
    }

    /**
     * Secures the connections; required, if only to switch TLS off explicitly.
     *
     * @param block describes TLS.
     * @since 1.0.0
     */
    public fun tls(block: TlsBuilder.() -> Unit) {
        isTlsDeclared = true
        tls = nested(TlsBuilder(), ::tls, block) ?: return
    }

    /**
     * Tunes the connections.
     *
     * @param block describes the connections.
     * @since 1.0.0
     */
    public fun connection(block: ConnectionBuilder.() -> Unit) {
        connection = nested(ConnectionBuilder(), ::connection, block) ?: return
    }

    /**
     * Sizes the pools.
     *
     * @param block describes the pools.
     * @since 1.0.0
     */
    public fun pool(block: PoolBuilder.() -> Unit) {
        pool = nested(PoolBuilder(), ::pool, block) ?: return
    }

    /**
     * Sets the defaults of every transaction.
     *
     * @param block describes the defaults.
     * @since 1.0.0
     */
    public fun transactions(block: TransactionBuilder.() -> Unit) {
        transactions = nested(TransactionBuilder(), ::transactions, block) ?: return
    }

    /**
     * Adds replicas and decides when one serves a read.
     *
     * @param block describes the replicas.
     * @since 1.0.0
     */
    public fun replicas(block: ReplicaBuilder.() -> Unit) {
        replicas = nested(ReplicaBuilder(), ::replicas, block) ?: return
    }

    /**
     * Decides how the database protects itself and its server.
     *
     * @param block describes the resilience.
     * @since 1.0.0
     */
    public fun resilience(block: ResilienceBuilder.() -> Unit) {
        resilience = nested(ResilienceBuilder(), ::resilience, block) ?: return
    }

    /**
     * Decides how the database keeps its tenants apart.
     *
     * @param block describes the tenancy.
     * @since 1.0.0
     */
    public fun tenancy(block: TenancyBuilder.() -> Unit) {
        tenancy = nested(TenancyBuilder(), ::tenancy, block) ?: return
    }

    /**
     * Decides where the database reports what it does.
     *
     * @param block describes the telemetry.
     * @since 1.0.0
     */
    public fun telemetry(block: TelemetryBuilder.() -> Unit) {
        telemetry = nested(TelemetryBuilder(), ::telemetry, block) ?: return
    }

    override fun assemble(): DatabaseConfiguration = DatabaseConfiguration(this)

    /**
     * The defaults of a database.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of a database unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_NAME: String = "postgres"

        /**
         * How long before credentials expire new ones are fetched unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_CREDENTIALS_REFRESH: Duration = 1.minutes
    }
}

private fun undeclaredTls(): TlsConfiguration {
    val builder = TlsBuilder()
    builder.isDisabled = true
    return builder.build()
}
