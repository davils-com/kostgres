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

package com.davils.kostgres.core.tenancy

import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

class TenantResolverTest : FunSpec({
    context("the resolver of the principal") {
        test("reads the tenant of the principal the caller runs as") {
            val caller = principal("alice") { tenant = "acme" }

            withPrincipal(caller) { TenantResolver.PRINCIPAL.tenant() } shouldBe "acme"
        }

        test("finds no tenant for a caller without a principal") {
            TenantResolver.PRINCIPAL.tenant().shouldBeNull()
        }
    }
})
