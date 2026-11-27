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

/**
 * Hands out the credentials a database logs in with.
 *
 * A database asks for credentials when it opens its first connection, shortly before the current ones expire, and
 * after the server refused a password; concurrent requests share one call. A provider is called on the coroutines of
 * the database, may suspend, such as to ask a secret store, and must not block.
 *
 * @since 1.0.0
 */
public fun interface CredentialsProvider {
    /**
     * The credentials to log in with now.
     *
     * @return the credentials.
     * @since 1.0.0
     */
    public suspend fun credentials(): Credentials

    /**
     * Providers of fixed credentials.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * A provider that always hands out [credentials].
         *
         * @param credentials the credentials.
         * @return the provider.
         * @since 1.0.0
         */
        public fun of(credentials: Credentials): CredentialsProvider = CredentialsProvider { credentials }

        /**
         * A provider that always hands out [user] with [password].
         *
         * @param user the role.
         * @param password the password, or `null` to log in with the client certificate.
         * @return the provider.
         * @throws IllegalArgumentException if [user] is not a valid role.
         * @since 1.0.0
         */
        public fun of(user: String, password: SecretText?): CredentialsProvider {
            val credentials = password?.let { secret -> Credentials.Password(user, secret) }
            return of(credentials ?: Credentials.Certificate(user))
        }
    }
}
