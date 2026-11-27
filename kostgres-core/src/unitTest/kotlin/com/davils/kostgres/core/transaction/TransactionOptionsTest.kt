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

package com.davils.kostgres.core.transaction

import com.davils.kore.core.budget.Deadline
import com.davils.kostgres.core.fixture.configured
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.replica.ReadPreference
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val OPERATION: String = "billing.charge"
private const val TOO_LONG: Int = 33

private fun builder(isReadOnly: Boolean = false): TransactionOptionsBuilder {
    val configuration = configured()
    return TransactionOptionsBuilder(
        defaults = configuration.transactions,
        replicas = configuration.replicas,
        socketTimeout = configuration.connection.socketTimeout,
        isReadOnly = isReadOnly,
    )
}

class TransactionOptionsTest : FunSpec({
    context("the options of a call") {
        test("keep every option they were given") {
            val deadline = Deadline.after(1.minutes)
            val given = builder(isReadOnly = true)
            given.operation = OPERATION
            given.isolation = Isolation.Serializable
            given.isRetried = false
            given.lockTimeout = 1.seconds
            given.statementTimeout = 2.seconds
            given.idleTimeout = 3.seconds
            given.timeout = 4.seconds
            given.preference = ReadPreference.ReplicaOnly
            given.after = Position(1)
            given.isPositionTracked = true
            given.deadline = deadline
            val options = given.build()

            options.operation shouldBe OPERATION
            options.isolation shouldBe Isolation.Serializable
            options.isRetried shouldBe false
            options.idleTimeout shouldBe 3.seconds
            options.timeout shouldBe 4.seconds
            options.preference shouldBe ReadPreference.ReplicaOnly
            options.after shouldBe Position(1)
            options.isPositionTracked shouldBe true
            options.deadline shouldBe deadline
            options.isReadOnly shouldBe true
            options.toString() shouldContain OPERATION
        }

        test("report a malformed operation and timeouts out of order") {
            val given = builder()
            given.operation = "Not An Operation!"
            given.lockTimeout = 10.seconds
            given.statementTimeout = 5.seconds
            given.timeout = 1.seconds
            val paths = given.validate().violations.map { violation -> violation.path.toString() }

            paths shouldContainAll listOf("operation", "lockTimeout", "statementTimeout")
        }

        test("report an operation that is too long and a statement timeout beyond the socket timeout") {
            val given = builder()
            given.operation = "a".repeat(TOO_LONG)
            given.statementTimeout = 10.minutes
            given.timeout = 10.minutes
            val paths = given.validate().violations.map { violation -> violation.path.toString() }

            paths shouldContainAll listOf("operation", "statementTimeout")
        }
    }
})
