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

/**
 * The role a connection logs in as, and how it proves who it is.
 *
 * A role without a [password] logs in with the client certificate of the TLS context, which the database checks
 * when it is built. Credentials with an [expiresAt], such as the short-lived passwords of a secret store or the
 * tokens of a cloud provider, are fetched again shortly before they expire, and connections that were opened with
 * the old ones are replaced as they are returned.
 *
 * @property user the role, one to 63 characters without control characters.
 * @property password the password, or `null` to log in with the client certificate. Kostgres reveals it only for
 *   the moment the driver opens a connection and never destroys it; the provider owns it.
 * @property expiresAt when the credentials stop working, or `null` if they do not expire.
 * @throws IllegalArgumentException if [user] is empty, longer than 63 characters or contains a control character.
 * @since 1.0.0
 */
public class Credentials(
    public val user: String,
    public val password: SecretText?,
    public val expiresAt: Instant? = null,
) {
    init {
        require(isUser(user)) { "A user is 1 to $MAX_USER_LENGTH characters without control characters" }
    }

    override fun equals(other: Any?): Boolean =
        other is Credentials && other.user == user && other.password === password && other.expiresAt == expiresAt

    override fun hashCode(): Int = user.hashCode() * HASH_FACTOR + expiresAt.hashCode()

    override fun toString(): String = "Credentials(user=$user, password=${password?.let { MASK }}, " +
        "expiresAt=$expiresAt)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
        private const val MASK: String = "****"

        private fun isUser(user: String): Boolean =
            user.length in 1..MAX_USER_LENGTH && user.none { character -> character.isISOControl() }
    }
}
