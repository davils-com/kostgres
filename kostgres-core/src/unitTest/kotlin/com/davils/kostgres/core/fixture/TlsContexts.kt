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

package com.davils.kostgres.core.fixture

import com.davils.kostgres.testing.pki.TestPki
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.path.PinSet
import kotlinx.io.bytestring.ByteString

private const val PIN_LENGTH: Int = 32

internal object TlsContexts {
    val client: TlsContext by lazy { TestPki.shared.context() }

    val direct: TlsContext by lazy { TestPki.shared.context { applicationProtocols = listOf("postgresql") } }

    val mutual: TlsContext by lazy { TestPki.shared.context(TestPki.shared.client(USER)) }

    val pinned: TlsContext by lazy {
        val configuration = tls(TlsRole.Client, Crypto()) {
            trust {
                anchors = listOf(TestPki.shared.anchor)
                revocation = RevocationMode.Off
                pins = PinSet(setOf(ByteString(ByteArray(PIN_LENGTH))))
            }
            isHostnameVerified = false
        }
        TlsContext(configuration)
    }
}
