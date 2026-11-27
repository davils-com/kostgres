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

package com.davils.kostgres.fixture.pki

import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.IssuanceRequest
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.keystore.Identities
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.PublicKey
import com.davils.krypt.tls.TlsConfigurationBuilder
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.name.GeneralName
import com.davils.krypt.x509.name.distinguishedName
import com.davils.krypt.x509.path.TrustAnchor
import kotlinx.coroutines.runBlocking
import kotlin.time.Duration.Companion.days

public class TestPki private constructor(private val authority: CertificateAuthority, private val crypto: Crypto) {
    public val anchor: TrustAnchor get() = TrustAnchor.of(authority.certificate)

    public val server: ServerMaterial by lazy { runBlocking { serverMaterial() } }

    public fun client(user: String): Identity = runBlocking { issued(CertificateProfile.TlsClient, user, emptyList()) }

    public fun context(
        identity: Identity? = null,
        configure: TlsConfigurationBuilder.() -> Unit = {},
    ): TlsContext {
        val configuration = tls(TlsRole.Client, crypto) {
            trust {
                anchors = listOf(anchor)
                revocation = RevocationMode.Off
            }
            identities = listOfNotNull(identity)
            configure()
        }
        return TlsContext(configuration)
    }

    private suspend fun serverMaterial(): ServerMaterial {
        val pair = crypto.keys.generate(KeyType.P256)
        val names = listOf(GeneralName.Dns(HOST))
        val certificate = certificateOf(pair.publicKey, CertificateProfile.TlsServer, SERVER, names)
        val certificates = Certificates(crypto)
        return ServerMaterial(
            chain = certificates.encodePem(certificate),
            key = crypto.keys.encodePem(pair.privateKey),
            authority = certificates.encodePem(authority.certificate),
        )
    }

    private suspend fun issued(profile: CertificateProfile, name: String, names: List<GeneralName>): Identity {
        val pair = crypto.keys.generate(KeyType.P256)
        val certificate = certificateOf(pair.publicKey, profile, name, names)
        val identity = Identities(crypto).of(pair.privateKey, listOf(certificate))
        return checkNotNull(identity.getOrNull()) { "The issued key does not fit its certificate" }
    }

    private suspend fun certificateOf(
        publicKey: PublicKey,
        profile: CertificateProfile,
        name: String,
        names: List<GeneralName>,
    ): Certificate {
        val request = IssuanceRequest(
            subject = distinguishedName { commonName(name) },
            publicKey = publicKey,
            profile = profile,
            names = names,
            validity = DAYS.days,
        )
        val outcome = authority.issue(request)
        return checkNotNull(outcome.getOrNull()) { "The authority refused the request: $outcome" }
    }

    public companion object {
        public const val HOST: String = "localhost"
        private const val SERVER: String = "kostgres-test-server"
        private const val ROOT: String = "kostgres-test-root"
        private const val DAYS: Int = 30

        public val shared: TestPki by lazy { runBlocking { create() } }

        public suspend fun create(): TestPki {
            val crypto = Crypto()
            val pair = crypto.keys.generate(KeyType.P256)
            val signer = crypto.signatures.signer(pair.privateKey)
            val root = CertificateAuthority.createRoot(
                crypto = crypto,
                signer = signer,
                subject = distinguishedName { commonName(ROOT) },
                validity = (DAYS * 2).days,
            )
            val authority = CertificateAuthority(
                crypto = crypto,
                certificate = root,
                signer = signer,
                repository = MemoryRepository(),
            )
            return TestPki(authority, crypto)
        }
    }
}
