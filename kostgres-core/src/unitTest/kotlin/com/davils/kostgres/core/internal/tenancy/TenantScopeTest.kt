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

package com.davils.kostgres.core.internal.tenancy

import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.SqlState
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.internal.session.SessionBegin
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.transaction.Isolation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val missingSchema: DatabaseFailure = DatabaseFailure.Server(SqlState("3F000"))
private val otherFailure: DatabaseFailure = DatabaseFailure.Server(SqlState("23505"))
private val tenantSchema: Identifier = Identifier("tenant_acme")
private val refusedSchema: DatabaseFailure = DatabaseFailure.Unsupported(UnsupportedReason.TenantSchema)

class TenantScopeTest : FunSpec({
    context("the scope of a tenant") {
        test("names a missing schema of a tenant as the tenant schema") {
            val scope = TenantScope.Open(tenant = "acme", settings = emptyMap(), schema = tenantSchema)

            Tenancy.failureOf(scope = scope, failure = missingSchema) shouldBe refusedSchema
            Tenancy.failureOf(scope = scope, failure = otherFailure) shouldBe otherFailure
        }

        test("keeps a missing schema as it is without tenancy by schemas") {
            val scope = TenantScope.Open(tenant = "acme", settings = emptyMap())

            Tenancy.failureOf(scope = scope, failure = missingSchema) shouldBe missingSchema
            Tenancy.failureOf(scope = scope, failure = DatabaseFailure.NoTenant) shouldBe DatabaseFailure.NoTenant
        }
    }

    context("the begin of a transaction") {
        test("proves that the schema of the tenant exists") {
            val begin = SessionBegin(
                isolation = Isolation.ReadCommitted,
                isReadOnly = false,
                settings = mapOf("search_path" to tenantSchema.quoted),
                schema = tenantSchema,
            )

            begin.sql shouldBe "set transaction isolation level read committed read write; " +
                "select pg_catalog.set_config(?, ?, true), ?::pg_catalog.regnamespace"
            begin.parameters shouldBe listOf("search_path", tenantSchema.quoted, tenantSchema.quoted)
        }

        test("proves the schema even without settings") {
            val begin = SessionBegin(
                isolation = Isolation.ReadCommitted,
                isReadOnly = true,
                settings = emptyMap(),
                schema = tenantSchema,
            )

            begin.sql shouldBe "set transaction isolation level read committed read only; " +
                "select ?::pg_catalog.regnamespace"
        }
    }
})
