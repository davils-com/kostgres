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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.kheck.Logger
import com.davils.kostgres.core.connection.ConnectionConfiguration
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.endpoint.Endpoint
import com.davils.kostgres.core.internal.validation.applicationName
import com.davils.kostgres.core.internal.validation.positive
import com.davils.kostgres.core.internal.validation.shorter
import com.davils.kostgres.core.pool.PoolConfiguration
import com.davils.kostgres.core.replica.ReplicaConfiguration
import com.davils.kostgres.core.resilience.ResilienceConfiguration
import com.davils.kostgres.core.telemetry.TelemetryConfiguration
import com.davils.kostgres.core.tenancy.TenancyConfiguration
import com.davils.kostgres.core.tls.TlsConfiguration
import com.davils.kostgres.core.transaction.TransactionDefaults
import kotlin.time.Duration

private const val MAX_NAME_LENGTH: Int = 64
private const val NO_ENDPOINT: String = "none"

/**
 * A database as [DatabaseBuilder] describes it.
 *
 * @since 1.0.0
 */
public class DatabaseConfiguration internal constructor(builder: DatabaseBuilder) : Validatable {
    private val declaredEndpoint: Endpoint? = builder.endpoint
    private val declaredCredentials: CredentialsProvider? = builder.credentials
    private val isTlsDeclared: Boolean = builder.isTlsDeclared

    /**
     * The name of the database within the application.
     *
     * @since 1.0.0
     */
    public val name: String = builder.name

    /**
     * The name every session reports as `application_name`.
     *
     * @since 1.0.0
     */
    public val applicationName: String = builder.applicationName

    /**
     * How long before credentials expire the database fetches new ones.
     *
     * @since 1.0.0
     */
    public val credentialsRefresh: Duration = builder.credentialsRefresh

    /**
     * Whether a password may be sent while TLS is switched off.
     *
     * @since 1.0.0
     */
    public val isPlaintextPasswordAllowed: Boolean = builder.isPlaintextPasswordAllowed

    /**
     * What stands between the database and PostgreSQL.
     *
     * @since 1.0.0
     */
    public val profile: Profile = builder.profile

    /**
     * How the connections are secured.
     *
     * @since 1.0.0
     */
    public val tls: TlsConfiguration = builder.tls

    /**
     * How the connections are tuned.
     *
     * @since 1.0.0
     */
    public val connection: ConnectionConfiguration = builder.connection

    /**
     * How the pools are sized.
     *
     * @since 1.0.0
     */
    public val pool: PoolConfiguration = builder.pool

    /**
     * The defaults of every transaction.
     *
     * @since 1.0.0
     */
    public val transactions: TransactionDefaults = builder.transactions

    /**
     * The replicas and when one serves a read.
     *
     * @since 1.0.0
     */
    public val replicas: ReplicaConfiguration = builder.replicas

    /**
     * How the database protects itself and its server.
     *
     * @since 1.0.0
     */
    public val resilience: ResilienceConfiguration = builder.resilience

    /**
     * How the database keeps its tenants apart.
     *
     * @since 1.0.0
     */
    public val tenancy: TenancyConfiguration = builder.tenancy

    /**
     * Where the database reports what it does.
     *
     * @since 1.0.0
     */
    public val telemetry: TelemetryConfiguration = builder.telemetry

    /**
     * Where the database logs what an operator acts on.
     *
     * @since 2.0.0
     */
    public val logger: Logger = builder.logger

    /**
     * Takes the unexpected failures of the loops that run in the background, or `null` for none.
     *
     * @since 2.0.0
     */
    public val failures: FailureHandler? = builder.failures

    /**
     * The server of the database.
     *
     * @throws IllegalStateException if the configuration was not validated, which [postgres] always does.
     * @since 1.0.0
     */
    public val endpoint: Endpoint get() = checkNotNull(declaredEndpoint) { UNVALIDATED }

    /**
     * The provider of the credentials of the database.
     *
     * @throws IllegalStateException if the configuration was not validated, which [postgres] always does.
     * @since 1.0.0
     */
    public val credentials: CredentialsProvider get() = checkNotNull(declaredCredentials) { UNVALIDATED }

    override fun ValidationScope.validate() {
        if (!isName(name)) {
            fail(::name, "must be 1 to $MAX_NAME_LENGTH lower-case letters, digits and hyphens", INVALID_NAME)
        }
        applicationName(::applicationName, applicationName, Limits.MAX_APPLICATION_NAME_LENGTH)
        if (declaredEndpoint == null) fail(::endpoint, "is required, because it names the server", REQUIRED)
        if (declaredCredentials == null) fail(::credentials, "is required", REQUIRED)
        positive(::credentialsRefresh, credentialsRefresh)
        within(::transactions) {
            shorter(transactions::statementTimeout, transactions.statementTimeout, connection::socketTimeout)
        }
        secured()
        if (profile == Profile.TransactionPooler) pooled()
    }

    private fun ValidationScope.pooled() {
        if (connection.prepareThreshold != 0) {
            within(::connection) {
                fail(
                    connection::prepareThreshold,
                    "must be 0 behind a pooler in transaction mode",
                    ViolationCodes.PROFILE_CONFLICT,
                )
            }
        }
        val endpoint = declaredEndpoint ?: return
        if (endpoint.schema == null) return
        within(::endpoint) {
            fail(
                endpoint::schema,
                "is a setting of the session, which a pooler in transaction mode does not keep",
                ViolationCodes.PROFILE_CONFLICT,
            )
        }
    }

    override fun toString(): String =
        "DatabaseConfiguration(name=$name, applicationName=$applicationName, endpoint=${declaredEndpoint ?: NO_ENDPOINT}, tls=$tls)"

    private fun ValidationScope.secured() {
        if (!isTlsDeclared) {
            fail(::tls, "is required, if only to switch TLS off explicitly", ViolationCodes.TLS_REQUIRED)
            return
        }
        if (tls.isEnabled || isPlaintextPasswordAllowed) return
        fail(::tls, "would send a password in plain text unless that is allowed", ViolationCodes.PLAINTEXT_PASSWORD)
    }

    private companion object {
        private const val UNVALIDATED: String = "A configuration is validated before a database is built from it"
        private val REQUIRED: ViolationCode = ViolationCode.REQUIRED
        private val INVALID_NAME: ViolationCode = ViolationCodes.INVALID_NAME

        private fun isName(name: String): Boolean {
            if (name.isEmpty() || name.length > MAX_NAME_LENGTH) return false
            val isStart = name.first() in 'a'..'z' || name.first() in '0'..'9'
            return isStart && name.all(::isNameCharacter)
        }

        private fun isNameCharacter(character: Char): Boolean =
            character in 'a'..'z' || character in '0'..'9' || character == '-'
    }
}
