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

package com.davils.kostgres.migration

import java.security.MessageDigest

private const val MAX_VERSION_LENGTH: Int = 32
private const val MAX_DESCRIPTION_LENGTH: Int = 128
private const val MAX_SCRIPT_LENGTH: Int = 16 * 1024 * 1024
private const val DIGEST: String = "SHA-256"

private fun isVersion(version: String): Boolean {
    val parts = version.split('.')
    val isShaped = version.length in 1..MAX_VERSION_LENGTH && parts.isNotEmpty()
    return isShaped && parts.all { part -> part.isNotEmpty() && part.all(Char::isDigit) }
}

private fun isDescription(description: String): Boolean = description.length in 1..MAX_DESCRIPTION_LENGTH &&
    description.all { character -> character.isLetterOrDigit() || character in " _-" }

/**
 * One versioned migration: a script of SQL that brings the schema from the version before it to [version].
 *
 * The script is taken as it is and run by Flyway in one transaction; it is code of the application, which trusts it
 * by putting it into its source. Nothing of it is read from the file system.
 *
 * @property version the version, such as `1` or `2.1`: one to 32 digits and dots, without empty parts.
 * @property description what the migration does: one to 128 letters, digits, spaces, underscores and hyphens.
 * @property script the SQL, at most 16 MiB.
 * @throws IllegalArgumentException if a part breaks its rule.
 * @since 1.0.0
 */
public class Migration(public val version: String, public val description: String, public val script: String) {
    init {
        require(isVersion(version)) { "A version is 1 to $MAX_VERSION_LENGTH digits and dots without empty parts" }
        require(isDescription(description)) {
            "A description is 1 to $MAX_DESCRIPTION_LENGTH letters, digits, spaces, underscores and hyphens"
        }
        require(script.length <= MAX_SCRIPT_LENGTH) { "A script is at most $MAX_SCRIPT_LENGTH characters" }
    }

    /**
     * The SHA-256 of the script in lower-case hexadecimal, to compare the script with one applied elsewhere.
     *
     * @since 1.0.0
     */
    public val checksum: String by lazy {
        val digest = MessageDigest.getInstance(DIGEST).digest(script.encodeToByteArray())
        digest.toHexString()
    }

    override fun equals(other: Any?): Boolean =
        other is Migration && other.version == version && other.description == description && other.script == script

    override fun hashCode(): Int = listOf(version, description, script).hashCode()

    override fun toString(): String = "Migration(version=$version, description=$description)"
}
