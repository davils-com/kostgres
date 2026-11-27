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

import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.store.Revocation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.time.Clock

private const val PEM_CERTIFICATE: String = "-----BEGIN CERTIFICATE-----"
private const val CHAIN: String = "chain"
private const val KEY: String = "key"
private const val AUTHORITY: String = "authority"
private const val OTHER: String = "other"

class TestPkiTest : FunSpec({
    context("a test authority") {
        test("issues the server material and client identities it trusts") {
            val pki = TestPki.create()
            val server = pki.server
            server.chain shouldStartWith PEM_CERTIFICATE
            server.key shouldContain "PRIVATE KEY"
            server.authority shouldStartWith PEM_CERTIFICATE
            pki.server shouldBe server
            val identity = pki.client("kostgres_app")
            val context = pki.context(identity)
            context.keyManager.identities shouldContainExactly listOf(identity)
            pki.context().keyManager.identities shouldBe emptyList()
            pki.anchor shouldBe pki.anchor
            TestPki.shared shouldBe TestPki.shared
        }
    }

    context("the material of a server") {
        test("is equal by its parts and never prints them") {
            val material = ServerMaterial(chain = CHAIN, key = KEY, authority = AUTHORITY)
            material shouldBe ServerMaterial(chain = CHAIN, key = KEY, authority = AUTHORITY)
            material.hashCode() shouldBe ServerMaterial(chain = CHAIN, key = KEY, authority = AUTHORITY).hashCode()
            material shouldNotBe ServerMaterial(chain = OTHER, key = KEY, authority = AUTHORITY)
            material shouldNotBe ServerMaterial(chain = CHAIN, key = OTHER, authority = AUTHORITY)
            material shouldNotBe ServerMaterial(chain = CHAIN, key = KEY, authority = OTHER)
            material.equals(CHAIN) shouldBe false
            material.toString() shouldBe "ServerMaterial(chain, key, authority)"
        }
    }

    context("the repository of the authority") {
        test("records every certificate and revocation once and counts its lists") {
            val repository = MemoryRepository()
            val identity = TestPki.create().client("kostgres_app")
            val certificate = identity.chain.first()
            repository.record(certificate) shouldBe true
            repository.record(certificate) shouldBe false
            repository.find(certificate.serialNumber) shouldBe certificate
            repository.find(DerInteger.of(1)) shouldBe null
            val revocation = Revocation(serialNumber = certificate.serialNumber, revokedAt = Clock.System.now())
            repository.revoke(revocation) shouldBe true
            repository.revoke(revocation) shouldBe false
            repository.revocation(certificate.serialNumber) shouldBe revocation
            repository.revocations() shouldBe listOf(revocation)
            repository.nextCrlNumber() shouldBe 1L
            repository.nextCrlNumber() shouldBe 2L
        }
    }
})
