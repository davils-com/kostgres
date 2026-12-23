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

package com.davils.kostgres.outbox

import com.davils.knot.shutdown.report.TaskOutcome
import com.davils.knot.shutdown.shutdown
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Roles
import com.davils.kostgres.fixture.server.Servers
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class RelayShutdownsIntegrationTest : FunSpec({
    val server = Servers.secured

    test("fails the stop of a relay that does not settle its batch in time") {
        val name = server.createDatabase(owner = Roles.OWNER)
        val database = TestDatabases.secured(this, server, name)
        try {
            val outbox = database.outbox { pollInterval = 20.milliseconds }
            val owner = Credentials.Password(Roles.OWNER, SecretText.of(Roles.PASSWORD))
            val migrator = outbox.migrator(grantee = Identifier(Roles.APPLICATION)) { this.owner = owner }
            migrator.migrate()
            database.transaction {
                outbox.enqueue(this, OutboxMessage(topic = "orders", key = "1", payload = byteArrayOf(1))).bind()
            }
            val publishing = CompletableDeferred<Unit>()
            val relay = outbox.relay(this) {
                publishing.complete(Unit)
                delay(5.seconds)
            }
            publishing.await()
            val report = shutdown(this) { relay(relay, stopTimeout = 100.milliseconds) }.initiate()

            report.tasks
                .single()
                .outcome
                .shouldBeInstanceOf<TaskOutcome.Failed>()
        } finally {
            database.close()
            server.dropDatabase(name)
        }
    }
})
