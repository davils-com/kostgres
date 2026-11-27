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

package com.davils.kostgres.core.internal.tls

import com.davils.kostgres.core.fixture.TlsContexts
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import java.util.Properties

class SealedSocketFactoryTest : FunSpec({
    context("the sealed socket factory") {
        test("refuses properties that did not come through the sealed driver path") {
            shouldThrow<IllegalStateException> { SealedSocketFactory(Properties()) }
        }

        test("refuses a context handed in as text") {
            val forged = Properties()
            forged.setProperty(SealedSocketFactory.CONTEXT_PROPERTY, "kostgres-0123456789abcdef")

            shouldThrow<IllegalStateException> { SealedSocketFactory(forged) }
        }

        test("speaks through the TLS context of its connection") {
            val sealed = Properties()
            sealed[SealedSocketFactory.CONTEXT_PROPERTY] = TlsContexts.client

            val suites = SealedSocketFactory(sealed).supportedCipherSuites

            suites.toList().shouldNotBeEmpty()
        }
    }
})
