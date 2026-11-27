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

package com.davils.kostgres.migration

import com.davils.kostgres.core.failure.DatabaseFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val INIT: String = "init"
private const val OTHER: String = "other"
private val LATER: Duration = 2.seconds

private fun step(version: String = "1", description: String = INIT): Step =
    Step(version = version, description = description)

private fun drift(version: String? = "1", description: String = INIT, kind: DriftKind = DriftKind.Checksum): Drift =
    Drift(version = version, description = description, kind = kind)

private fun plan(
    pending: List<Step> = listOf(step()),
    drifts: List<Drift> = listOf(drift()),
    version: String? = "1",
): Plan = Plan(pending = pending, drifts = drifts, version = version)

private fun migrated(
    applied: List<Step> = listOf(step()),
    version: String? = "1",
    duration: Duration = 1.seconds,
): Migrated = Migrated(applied = applied, version = version, duration = duration)

private fun <T : Any> equalByParts(make: () -> T, vararg differing: T) {
    val made = make()
    made shouldBe make()
    made.hashCode() shouldBe make().hashCode()
    made.equals(Any()) shouldBe false
    differing.forEach { other -> made shouldNotBe other }
    made.toString().isNotBlank() shouldBe true
}

class ResultTest : FunSpec({
    context("the results of the migrator") {
        test("are equal by their parts") {
            equalByParts({ step() }, step(version = "2"), step(description = OTHER))
            equalByParts(
                make = { drift() },
                drift(version = null),
                drift(description = OTHER),
                drift(kind = DriftKind.Missing),
            )
            equalByParts({ plan() }, plan(pending = emptyList()), plan(drifts = emptyList()), plan(version = null))
            equalByParts(
                make = { migrated() },
                migrated(applied = emptyList()),
                migrated(version = null),
                migrated(duration = LATER),
            )
            val closed = MigrationFailure.Database(DatabaseFailure.Closed)
            equalByParts({ closed }, MigrationFailure.Database(DatabaseFailure.NoTenant))
            equalByParts({ MigrationFailure.Drifted(listOf(drift())) }, MigrationFailure.Drifted(emptyList()))
            equalByParts({ MigrationFailure.Source(INIT) }, MigrationFailure.Source(OTHER))
            equalByParts({ MigrationFailure.Engine(INIT) }, MigrationFailure.Engine(OTHER))
        }

        test("tell a current plan apart") {
            plan(pending = emptyList(), drifts = emptyList()).isCurrent shouldBe true
            plan(drifts = emptyList()).isCurrent shouldBe false
            plan(pending = emptyList()).isCurrent shouldBe false
        }
    }
})
