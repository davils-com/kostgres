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

import com.davils.kostgres.core.DatabaseConfiguration
import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.connection.ConnectionConfiguration
import com.davils.kostgres.core.internal.tls.SealedSocketFactory
import com.davils.kostgres.core.tls.TlsConfiguration
import kotlin.time.Duration

internal object DriverProperties {
    const val APPLICATION_NAME: String = "ApplicationName"
    const val SOCKET_TIMEOUT: String = "socketTimeout"
    const val USER: String = "user"
    const val PASSWORD: String = "password"
    const val REQUIRE_AUTHENTICATION: String = "requireAuth"
    const val SSL_MODE: String = "sslmode"
    const val SSL_FACTORY: String = "sslfactory"
    const val TARGET_SERVER_TYPE: String = "targetServerType"
    const val PREPARE_THRESHOLD: String = "prepareThreshold"
    const val STATEMENT_CACHE_QUERIES: String = "preparedStatementCacheQueries"
    const val MINIMUM_SERVER_VERSION: String = "18"
    const val SCRAM: String = "scram-sha-256"
    const val NO_AUTHENTICATION: String = "none"
    const val VERIFY_FULL: String = "verify-full"
    const val REQUIRE: String = "require"
    const val DISABLED: String = "disable"
    const val NONE: String = "0"

    private const val CONNECT_TIMEOUT: String = "connectTimeout"
    private const val LOGIN_TIMEOUT: String = "loginTimeout"
    private const val CANCEL_SIGNAL_TIMEOUT: String = "cancelSignalTimeout"
    private const val TCP_KEEP_ALIVE: String = "tcpKeepAlive"
    private const val TCP_NO_DELAY: String = "tcpNoDelay"
    private const val BINARY_TRANSFER: String = "binaryTransfer"
    private const val REWRITE_BATCHED_INSERTS: String = "reWriteBatchedInserts"
    private const val DEFAULT_ROW_FETCH_SIZE: String = "defaultRowFetchSize"
    private const val MAX_RESULT_BUFFER: String = "maxResultBuffer"
    private const val CURRENT_SCHEMA: String = "currentSchema"
    private const val ASSUME_MIN_SERVER_VERSION: String = "assumeMinServerVersion"
    private const val GSS_ENCRYPTION_MODE: String = "gssEncMode"
    private const val JAAS_LOGIN: String = "jaasLogin"
    private const val LOG_SERVER_ERROR_DETAIL: String = "logServerErrorDetail"
    private const val ANY_SERVER: String = "any"
    private const val LOAD_BALANCE_HOSTS: String = "loadBalanceHosts"
    private const val AUTOSAVE: String = "autosave"
    private const val NEVER: String = "never"
    private const val CLEANUP_SAVEPOINTS: String = "cleanupSavepoints"
    private const val SSL_NEGOTIATION: String = "sslNegotiation"
    private const val CHANNEL_BINDING: String = "channelBinding"

    fun of(configuration: DatabaseConfiguration): Map<String, String> {
        val schema = configuration.endpoint.schema?.let { name -> mapOf(CURRENT_SCHEMA to name.value) }
        return hardened(configuration) +
            tuned(configuration.connection, configuration.profile) +
            transport(configuration.tls) +
            schema.orEmpty()
    }

    fun authenticated(user: String, password: String?): Map<String, String> = mapOf(
        USER to user,
        PASSWORD to password.orEmpty(),
        REQUIRE_AUTHENTICATION to authenticationOf(password),
    )

    private fun authenticationOf(password: String?): String {
        if (password == null) return NO_AUTHENTICATION
        return SCRAM
    }

    private fun hardened(configuration: DatabaseConfiguration): Map<String, String> = mapOf(
        APPLICATION_NAME to configuration.applicationName,
        ASSUME_MIN_SERVER_VERSION to MINIMUM_SERVER_VERSION,
        GSS_ENCRYPTION_MODE to DISABLED,
        JAAS_LOGIN to false.toString(),
        LOG_SERVER_ERROR_DETAIL to configuration.telemetry.isDiagnosticsEnabled.toString(),
        BINARY_TRANSFER to true.toString(),
        TARGET_SERVER_TYPE to ANY_SERVER,
        LOAD_BALANCE_HOSTS to false.toString(),
        AUTOSAVE to NEVER,
        CLEANUP_SAVEPOINTS to false.toString(),
    )

    private fun tuned(connection: ConnectionConfiguration, profile: Profile): Map<String, String> {
        val buffer = connection.maxResultBuffer?.let { limit -> mapOf(MAX_RESULT_BUFFER to limit.bytes.toString()) }
        val tuned = mapOf(
            CONNECT_TIMEOUT to secondsOf(connection.connectTimeout),
            LOGIN_TIMEOUT to secondsOf(connection.loginTimeout),
            SOCKET_TIMEOUT to secondsOf(connection.socketTimeout),
            CANCEL_SIGNAL_TIMEOUT to secondsOf(connection.cancelTimeout),
            TCP_KEEP_ALIVE to connection.isKeepAlive.toString(),
            TCP_NO_DELAY to connection.isTcpNoDelay.toString(),
            PREPARE_THRESHOLD to prepareThresholdOf(connection, profile),
            STATEMENT_CACHE_QUERIES to statementCacheOf(connection, profile),
            REWRITE_BATCHED_INSERTS to connection.isBatchRewritten.toString(),
            DEFAULT_ROW_FETCH_SIZE to connection.fetchSize.toString(),
        )
        return tuned + buffer.orEmpty()
    }

    private fun prepareThresholdOf(connection: ConnectionConfiguration, profile: Profile): String {
        if (profile == Profile.TransactionPooler) return NONE
        return connection.prepareThreshold.toString()
    }

    private fun statementCacheOf(connection: ConnectionConfiguration, profile: Profile): String {
        if (profile == Profile.TransactionPooler) return NONE
        return connection.statementCacheSize.toString()
    }

    private fun transport(tls: TlsConfiguration): Map<String, String> {
        if (!tls.isEnabled || tls.context == null) return mapOf(SSL_MODE to DISABLED)
        return mapOf(
            SSL_MODE to modeOf(tls),
            SSL_FACTORY to SealedSocketFactory::class.java.name,
            SSL_NEGOTIATION to tls.negotiation.driverValue,
            CHANNEL_BINDING to tls.channelBinding.driverValue,
        )
    }

    private fun modeOf(tls: TlsConfiguration): String {
        val configuration = tls.context?.configuration
        if (configuration?.isHostnameVerified == true) return VERIFY_FULL
        return REQUIRE
    }

    private fun secondsOf(duration: Duration): String = duration.inWholeSeconds.toString()
}
