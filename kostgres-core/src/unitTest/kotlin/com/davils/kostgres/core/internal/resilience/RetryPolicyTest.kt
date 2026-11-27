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

package com.davils.kostgres.core.internal.resilience

import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.failure.SqlState
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.failure.UnsupportedReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe

private fun server(state: String): DatabaseFailure = DatabaseFailure.Server(checkNotNull(SqlState.parseOrNull(state)))

private val retried: List<String> = listOf(
    "40000", "40001", "40P01", "25006", "53100", "53200", "53300", "53400",
    "57P01", "57P02", "57P03", "57P05",
)

private const val REJECTED: Int = 2

private val permanent: List<String> = listOf("23505", "42601", "22012", "42501", "0A000")

private val others: List<DatabaseFailure> = listOf(
    DatabaseFailure.Timeout(kind = TimeoutKind.Statement, phase = Phase.Execute),
    DatabaseFailure.Rejected(RejectionKind.CircuitOpen),
    DatabaseFailure.Tls(),
    DatabaseFailure.Unsupported(UnsupportedReason.ServerVersion),
    DatabaseFailure.Incompatible(IncompatibleReason.WriteInRead),
    DatabaseFailure.Invalid(DatabaseBuilder().validate()),
    DatabaseFailure.NoReplica,
    DatabaseFailure.NoTenant,
    DatabaseFailure.ForeignTenant,
    DatabaseFailure.Closed,
)

class RetryPolicyTest : FunSpec({
    context("a failure the server rolled back") {
        withTests(nameFn = { state -> "is tried again for $state" }, ts = retried) { state ->
            RetryPolicy.isRetryable(server(state)) shouldBe true
        }
    }

    context("a failure of the statement itself") {
        withTests(nameFn = { state -> "is never tried again for $state" }, ts = permanent) { state ->
            RetryPolicy.isRetryable(server(state)) shouldBe false
        }
    }

    context("a broken connection") {
        test("is tried again before the commit and never after it") {
            RetryPolicy.isRetryable(DatabaseFailure.Connection(Phase.Execute)) shouldBe true
            RetryPolicy.isRetryable(DatabaseFailure.Connection(Phase.Commit)) shouldBe false
        }
    }

    context("every other failure") {
        withTests(nameFn = { failure -> "is never tried again: $failure" }, ts = others) { failure ->
            RetryPolicy.isRetryable(failure) shouldBe false
        }
    }

    context("a fault of the server") {
        test("is a broken connection, a failed TLS session, a socket timeout or a fault class of the server") {
            RetryPolicy.isServerFault(DatabaseFailure.Connection(Phase.Connect)) shouldBe true
            RetryPolicy.isServerFault(DatabaseFailure.Tls()) shouldBe true
            RetryPolicy.isServerFault(DatabaseFailure.Timeout(TimeoutKind.Socket, Phase.Execute)) shouldBe true
            RetryPolicy.isServerFault(DatabaseFailure.Timeout(TimeoutKind.Lock, Phase.Execute)) shouldBe false
            RetryPolicy.isServerFault(server("57P01")) shouldBe true
            RetryPolicy.isServerFault(server("08006")) shouldBe true
            RetryPolicy.isServerFault(server("23505")) shouldBe false
        }

        withTests(
            nameFn = { failure -> "is never a call that was refused: $failure" },
            ts = others.drop(REJECTED),
        ) { failure ->
            RetryPolicy.isServerFault(failure) shouldBe (failure is DatabaseFailure.Tls)
        }
    }
})
