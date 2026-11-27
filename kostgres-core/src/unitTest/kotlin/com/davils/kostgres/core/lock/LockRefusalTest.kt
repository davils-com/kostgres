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

package com.davils.kostgres.core.lock

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.Profile
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.fixture.unopened
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val KEY: LockKey = LockKey.of("unit")
private val pooler: DatabaseBuilder.() -> Unit = {
    profile = Profile.TransactionPooler
    connection { prepareThreshold = 0 }
}
private val pooled: Outcome<Nothing, DatabaseFailure> =
    Outcome.Failure(DatabaseFailure.Unsupported(UnsupportedReason.TransactionPooler))

class LockRefusalTest : FunSpec({
    context("a leader election") {
        test("is refused behind a pooler in transaction mode") {
            unopened(this, pooler) { database ->
                database.leader(KEY, this) shouldBe pooled
            }
        }

        test("reports invalid options before it starts") {
            unopened(this) { database ->
                val elected = database.leader(KEY, this) {
                    retry = 10.seconds
                    maxRetry = 1.seconds
                    heartbeat = Duration.ZERO
                }

                val failure = elected.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
                val invalid = failure.shouldBeInstanceOf<DatabaseFailure.Invalid>()
                invalid.report.violations.size shouldBe 2
            }
        }

        test("is refused by a closed database") {
            unopened(this) { database ->
                database.close()

                database.leader(KEY, this) shouldBe Outcome.Failure(DatabaseFailure.Closed)
            }
        }
    }

    context("a session lock") {
        test("is refused behind a pooler in transaction mode") {
            unopened(this, pooler) { database ->
                database.sessionLock(KEY) { "never" } shouldBe pooled
            }
        }

        test("reports a negative wait and a heartbeat that is not positive") {
            unopened(this) { database ->
                val options: SessionLockOptionsBuilder.() -> Unit = {
                    wait = (-1).seconds
                    heartbeat = Duration.ZERO
                }
                val locked = database.sessionLock(KEY, options) { "never" }

                val failure = locked.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
                val invalid = failure.shouldBeInstanceOf<DatabaseFailure.Invalid>()
                invalid.report.violations.size shouldBe 2
            }
        }
    }
})
