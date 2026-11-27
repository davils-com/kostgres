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

package com.davils.kostgres.core.credentials

import com.davils.krypt.core.SecretText
import kotlin.time.Instant

private const val MAX_USER_LENGTH: Int = 63
private const val MASK: String = "****"
private const val HASH_FACTOR: Int = 31
private const val INVALID_USER: String = "A user is 1 to $MAX_USER_LENGTH characters without control characters"

private fun isUser(user: String): Boolean =
    user.length in 1..MAX_USER_LENGTH && user.none { character -> character.isISOControl() }

/**
 * The role a connection logs in as, and how it proves who it is: a password checked with SCRAM-SHA-256, a token of a
 * cloud provider or the client certificate of the TLS context.
 *
 * Credentials with an [expiresAt], such as the short-lived passwords of a secret store or the tokens of a cloud
 * provider, are fetched again shortly before they expire, also while the database is idle, and connections that were
 * opened with the old ones are replaced as they are returned. Expired credentials are never used.
 *
 * @since 1.0.0
 */
public sealed interface Credentials {
    /**
     * The role, one to 63 characters without control characters.
     *
     * @since 1.0.0
     */
    public val user: String

    /**
     * When the credentials stop working, or `null` if they do not expire.
     *
     * @since 1.0.0
     */
    public val expiresAt: Instant?

    /**
     * A password, which the server must check with SCRAM-SHA-256; any other method is refused.
     *
     * @property user the role, one to 63 characters without control characters.
     * @property password the password. Kostgres reveals it only for the moment the driver opens a connection and
     *   never destroys it; the provider owns it.
     * @property expiresAt when the password stops working, or `null` if it does not expire.
     * @throws IllegalArgumentException if [user] is not a valid role.
     * @since 1.0.0
     */
    public class Password(
        override val user: String,
        public val password: SecretText,
        override val expiresAt: Instant? = null,
    ) : Credentials {
        init {
            require(isUser(user)) { INVALID_USER }
        }

        override fun equals(other: Any?): Boolean =
            other is Password && other.user == user && other.password === password && other.expiresAt == expiresAt

        override fun hashCode(): Int = user.hashCode() * HASH_FACTOR + expiresAt.hashCode()

        override fun toString(): String = "Password(user=$user, password=$MASK, expiresAt=${expiresAt ?: "never"})"
    }

    /**
     * A short-lived token of a cloud provider, such as an IAM authentication token of Amazon RDS or an access token of
     * Microsoft Entra ID. These providers check the token as a password sent in clear text, so Kostgres sends a token
     * only over TLS and refuses a connection without it.
     *
     * @property user the role, one to 63 characters without control characters.
     * @property token the token. Kostgres reveals it only for the moment the driver opens a connection.
     * @property expiresAt when the token stops working.
     * @throws IllegalArgumentException if [user] is not a valid role.
     * @since 1.0.0
     */
    public class Token(
        override val user: String,
        public val token: SecretText,
        override val expiresAt: Instant,
    ) : Credentials {
        init {
            require(isUser(user)) { INVALID_USER }
        }

        override fun equals(other: Any?): Boolean =
            other is Token && other.user == user && other.token === token && other.expiresAt == expiresAt

        override fun hashCode(): Int = user.hashCode() * HASH_FACTOR + expiresAt.hashCode()

        override fun toString(): String = "Token(user=$user, token=$MASK, expiresAt=$expiresAt)"
    }

    /**
     * The client certificate of the TLS context proves the role; no password travels. A database whose TLS context
     * presents no client identity refuses these credentials.
     *
     * @throws IllegalArgumentException if [user] is not a valid role.
     * @since 1.0.0
     */
    public class Certificate(override val user: String) : Credentials {
        override val expiresAt: Instant? get() = null

        init {
            require(isUser(user)) { INVALID_USER }
        }

        override fun equals(other: Any?): Boolean = other is Certificate && other.user == user

        override fun hashCode(): Int = user.hashCode()

        override fun toString(): String = "Certificate(user=$user)"
    }
}
