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

import com.davils.knot.shutdown.ShutdownPhase
import com.davils.knot.shutdown.report.TaskReport
import com.davils.knot.shutdown.shutdown
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.fixture.scripted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun TaskReport.named(): Pair<String, ShutdownPhase> = name.value to phase

class DatabaseShutdownsTest : FunSpec({
    context("the shutdown of a database") {
        test("drains it and closes it while resources are released") {
            scripted(this) { database ->
                val report = shutdown(this) { postgres(database) }.initiate()

                report.isClean shouldBe true
                report.tasks.map { task -> task.named() } shouldBe listOf(
                    "postgres-drain" to ShutdownPhase.Release,
                    "postgres-close" to ShutdownPhase.Release,
                )
                database.connect() shouldBe Outcome.Failure(DatabaseFailure.Closed)
            }
        }

        test("takes the names it is given") {
            scripted(this) { database ->
                val report = shutdown(this) { postgres(database, name = "orders") }.initiate()

                report.tasks.map { task -> task.name.value } shouldBe listOf("orders-drain", "orders-close")
            }
        }
    }
})
