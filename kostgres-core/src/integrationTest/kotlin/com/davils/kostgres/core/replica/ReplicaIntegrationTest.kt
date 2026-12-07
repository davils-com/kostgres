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

package com.davils.kostgres.core.replica

import com.davils.kollect.core.health.Health
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Servers
import com.davils.kostgres.testing.pki.TestPki
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val SETTLED = 30.seconds
private val POLL = 100.milliseconds

private suspend fun Database.isOnStandby(preference: ReadPreference): Boolean? {
    val asked = statement("select pg_is_in_recovery() as standby")
    val answered = read(
        { this.preference = preference },
    ) { single(asked) { row -> row["standby", SqlType.Bool] }.bind() }
    return answered.getOrNull()
}

private suspend fun awaitServing(database: Database, isServing: Boolean) {
    withTimeout(SETTLED) {
        while (database.isOnStandby(ReadPreference.ReplicaPreferred) != isServing) delay(POLL)
    }
}

private suspend fun Database.isPrimary(): Outcome<Boolean?, DatabaseFailure> {
    val promoted = statement("select not pg_is_in_recovery() as primary")
    return transaction { single(promoted) { row -> row["primary", SqlType.Bool] }.bind() }
}

private suspend fun awaitPromotion(database: Database): Outcome<Boolean?, DatabaseFailure> = withTimeout(SETTLED) {
    var outcome = database.isPrimary()
    while (outcome !is Outcome.Success) {
        delay(POLL)
        outcome = database.isPrimary()
    }
    outcome
}

class ReplicaIntegrationTest : FunSpec({
    val replication = Servers.replicated

    test("reads from the standby, waits for its own writes and stops reading from a paused standby") {
        val name = replication.primary.createDatabase()
        val database = TestDatabases.secured(this, replication.primary, name) {
            replicas {
                replica(TestPki.HOST, Port(replication.standby.port))
                preference = ReadPreference.ReplicaPreferred
                checkInterval = 200.milliseconds
                maxDelay = 2.seconds
                catchUpTimeout = 10.seconds
            }
        }
        try {
            awaitServing(database, isServing = true)
            database.check() shouldBe Health.Up
            val committed = database.committed({ isPositionTracked = true }) {
                execute(statement("create table seen (id bigint)")).bind()
                execute(statement("insert into seen values (1)")).bind()
            }
            val position = committed.getOrNull()?.position
            position shouldNotBe null
            val seen = database.read({
                after = position
                preference = ReadPreference.ReplicaOnly
            }) { single(statement("select count(*) as n from seen")) { row -> row["n", SqlType.Int8] }.bind() }
            seen shouldBe Outcome.Success(1L)
            replication.pause()
            database.transaction { execute(statement("insert into seen values (2)")).bind() }
            awaitServing(database, isServing = false)
            replication.resume()
            awaitServing(database, isServing = true)
        } finally {
            replication.resume()
            database.close()
        }
    }

    test("fails over to a promoted standby once the primary is gone") {
        val name = replication.primary.createDatabase()
        val database = TestDatabases.secured(
            scope = this,
            server = replication.primary,
            database = name,
            failovers = listOf(replication.standby.port),
        )
        try {
            database.connect().getOrNull() shouldNotBe null
            replication.promote()
            replication.primary.stop()
            awaitPromotion(database) shouldBe Outcome.Success(true)
        } finally {
            database.close()
        }
    }
})
