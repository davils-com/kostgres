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

package com.davils.kostgres.core

import com.davils.kore.core.validation.report.ValidationException
import com.davils.kostgres.core.fixture.DATABASE
import com.davils.kostgres.core.fixture.TlsContexts
import com.davils.kostgres.core.fixture.USER
import com.davils.kostgres.core.name.Identifier
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder

private fun refusalsOf(configure: DatabaseBuilder.() -> Unit): List<Pair<String, String>> {
    val builder = DatabaseBuilder()
    builder.applicationName = "unit"
    builder.credentials(USER, SecretText.of("secret"))
    builder.tls { context = TlsContexts.client }
    builder.configure()
    val refused = shouldThrow<ValidationException> { builder.build() }
    return refused.report.violations.map { violation -> violation.path.toString() to violation.code.value }
}

class PoolerProfileTest : FunSpec({
    context("a database behind a pooler in transaction mode") {
        test("reports a prepare threshold other than 0 and a schema of the session") {
            val refusals = refusalsOf {
                profile = Profile.TransactionPooler
                endpoint {
                    database = DATABASE
                    schema = Identifier("app")
                }
                connection { prepareThreshold = 5 }
            }

            refusals shouldContainExactlyInAnyOrder listOf(
                "connection.prepareThreshold" to "kostgres.profile-conflict",
                "endpoint.schema" to "kostgres.profile-conflict",
            )
        }
    }
})
