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

package com.davils.kostgres.testing.pki

/**
 * The material of a test server in PEM: its certificate chain, its private key and the certificate of the authority
 * that issued it.
 *
 * @property chain the certificate chain of the server.
 * @property key the private key of the server.
 * @property authority the root certificate of the issuing authority.
 * @since 1.0.0
 */
public class ServerMaterial(public val chain: String, public val key: String, public val authority: String) {
    override fun equals(other: Any?): Boolean =
        other is ServerMaterial && other.chain == chain && other.key == key && other.authority == authority

    override fun hashCode(): Int {
        val partial = chain.hashCode() * HASH_FACTOR + key.hashCode()
        return partial * HASH_FACTOR + authority.hashCode()
    }

    override fun toString(): String = "ServerMaterial(chain, key, authority)"

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
