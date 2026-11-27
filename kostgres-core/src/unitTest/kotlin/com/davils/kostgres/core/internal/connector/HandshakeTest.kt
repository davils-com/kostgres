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

package com.davils.kostgres.core.internal.connector

import com.davils.kostgres.core.failure.UnsupportedReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val SUPPORTED: Int = 180_001
private const val UTF8: String = "UTF8"

private fun factsOf(
    versionNumber: Int = SUPPORTED,
    encoding: String = UTF8,
    isStandardStrings: Boolean = true,
    isPrivileged: Boolean = false,
    isReadOnly: Boolean = false,
    isInRecovery: Boolean = false,
): ServerFacts = ServerFacts(
    versionNumber = versionNumber,
    encoding = encoding,
    isStandardStrings = isStandardStrings,
    isPrivileged = isPrivileged,
    isReadOnly = isReadOnly,
    isInRecovery = isInRecovery,
)

private val primary: Handshake = Handshake(isRoleRestricted = false, isWritable = true)
private val tenanted: Handshake = Handshake(isRoleRestricted = true, isWritable = true)
private val replica: Handshake = Handshake(isRoleRestricted = true, isWritable = false)

class HandshakeTest : FunSpec({
    context("the version") {
        test("accepts PostgreSQL 18 and refuses anything older") {
            primary.refusalOf(factsOf(versionNumber = Handshake.MINIMUM_VERSION)) shouldBe null
            primary.refusalOf(factsOf(versionNumber = Handshake.MINIMUM_VERSION - 1)) shouldBe
                UnsupportedReason.ServerVersion
        }
    }

    context("the encoding") {
        test("refuses a database that does not store UTF-8") {
            primary.refusalOf(factsOf(encoding = "LATIN1")) shouldBe UnsupportedReason.ServerEncoding
        }
    }

    context("string literals") {
        test("are refused when a backslash in them is an escape") {
            primary.refusalOf(factsOf(isStandardStrings = false)) shouldBe UnsupportedReason.NonStandardStrings
        }
    }

    context("the role") {
        test("is refused under tenancy when it is a superuser or bypasses row level security") {
            tenanted.refusalOf(factsOf(isPrivileged = true)) shouldBe UnsupportedReason.PrivilegedRole
            replica.refusalOf(factsOf(isPrivileged = true)) shouldBe UnsupportedReason.PrivilegedRole
        }

        test("is accepted without tenancy whatever its rights") {
            primary.refusalOf(factsOf(isPrivileged = true)) shouldBe null
        }
    }

    context("writes") {
        test("are required of the primary") {
            primary.refusalOf(factsOf(isReadOnly = true)) shouldBe UnsupportedReason.ReadOnlyPrimary
        }

        test("are not required of a replica") {
            replica.refusalOf(factsOf(isReadOnly = true)) shouldBe null
        }
    }

    context("the facts") {
        test("name the version of the server as major and minor") {
            factsOf(versionNumber = 180_006).version shouldBe "18.6"
        }

        test("hold nothing until a connection was checked") {
            Handshake(isRoleRestricted = false, isWritable = true).facts shouldBe null
        }
    }
})
