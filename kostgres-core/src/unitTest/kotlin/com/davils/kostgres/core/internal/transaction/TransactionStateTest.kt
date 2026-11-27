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

package com.davils.kostgres.core.internal.transaction

import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.IncompatibleReason
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.failure.SqlState
import com.davils.kostgres.core.failure.TimeoutKind
import com.davils.kostgres.core.failure.UnsupportedReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun server(state: String): DatabaseFailure = DatabaseFailure.Server(checkNotNull(SqlState.parseOrNull(state)))

private const val UNIQUE: String = "23505"

class TransactionStateTest : FunSpec({
    context("a failure that ends the session") {
        test("is a fatal condition, a connection exception, a broken connection or a session timeout") {
            TransactionState.endsSession(server("57P01")) shouldBe true
            TransactionState.endsSession(server("25006")) shouldBe true
            TransactionState.endsSession(server("08006")) shouldBe true
            TransactionState.endsSession(DatabaseFailure.Connection(Phase.Execute)) shouldBe true
            TransactionState.endsSession(DatabaseFailure.Tls()) shouldBe true
            TransactionState.endsSession(DatabaseFailure.Timeout(TimeoutKind.Socket, Phase.Execute)) shouldBe true
            TransactionState.endsSession(DatabaseFailure.Timeout(TimeoutKind.Transaction, Phase.Execute)) shouldBe true
        }

        test("is never a failure of a statement or a refusal") {
            TransactionState.endsSession(server(UNIQUE)) shouldBe false
            TransactionState.endsSession(DatabaseFailure.Timeout(TimeoutKind.Statement, Phase.Execute)) shouldBe false
            listOf(
                DatabaseFailure.Rejected(RejectionKind.Saturated),
                DatabaseFailure.Unsupported(UnsupportedReason.ServerVersion),
                DatabaseFailure.Incompatible(IncompatibleReason.Ended),
                DatabaseFailure.Invalid(DatabaseBuilder().validate()),
                DatabaseFailure.NoReplica,
                DatabaseFailure.NoTenant,
                DatabaseFailure.ForeignTenant,
                DatabaseFailure.Closed,
            ).forEach { failure -> TransactionState.endsSession(failure) shouldBe false }
        }
    }

    context("the state of a transaction") {
        test("keeps its first failure, poisons the session for a fatal one and recovers after a savepoint") {
            val state = TransactionState()
            state.fail(server(UNIQUE))
            state.fail(server("40001"))

            state.failure shouldBe server(UNIQUE)
            state.isPoisoned shouldBe false
            state.recover()
            state.failure shouldBe null
            state.fail(DatabaseFailure.Connection(Phase.Execute))
            state.isPoisoned shouldBe true
        }

        test("is replayable until it consumed input and counts its savepoints") {
            val state = TransactionState()

            state.isReplayable shouldBe true
            state.consume()
            state.isReplayable shouldBe false
            state.nextSavepoint() shouldBe "kostgres_savepoint_1"
            state.nextSavepoint() shouldBe "kostgres_savepoint_2"
            state.isCancelled shouldBe false
            state.cancel()
            state.isCancelled shouldBe true
        }

        test("cannot commit once a call of it was cancelled") {
            val state = TransactionState()

            state.cancel()
            state.failure shouldBe DatabaseFailure.Connection(Phase.Execute)
            state.isPoisoned shouldBe true
            state.recover()
            state.failure shouldBe DatabaseFailure.Connection(Phase.Execute)
        }
    }
})
