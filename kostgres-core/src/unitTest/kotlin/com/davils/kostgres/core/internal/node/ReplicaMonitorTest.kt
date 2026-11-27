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

package com.davils.kostgres.core.internal.node

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.fixture.FakeAnswer
import com.davils.kostgres.core.fixture.ScriptedPool
import com.davils.kostgres.core.fixture.ScriptedSession
import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.fixture.sqlFailure
import com.davils.kostgres.core.replica.ReadPreference
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val HEAD: String = "0/20"
private const val POSITION: String = "position"
private const val DELAY: String = "delay"
private const val REPLAY_DELAY: Long = 5

private fun answering(replay: FakeAnswer): ScriptedPool {
    val answer: (String) -> FakeAnswer = { sql ->
        replay.takeIf { sql == ReplicaMonitor.REPLAY_POSITION } ?: FakeAnswer(rows = listOf(mapOf(POSITION to HEAD)))
    }
    return ScriptedPool { ScriptedSession(connection = fakeConnection(answer)) }
}

private suspend fun Database.readsReplica(): Outcome<Int, DatabaseFailure> =
    read(options = { preference = ReadPreference.ReplicaOnly }) { 1 }

class ReplicaMonitorTest : FunSpec({
    context("the monitor of replicas") {
        test("lets a replica that replays close behind the primary serve reads") {
            scripted(
                scope = this,
                primary = answering(FakeAnswer()),
                replicas = listOf(
                    answering(FakeAnswer(rows = listOf(mapOf(POSITION to "0/18", DELAY to REPLAY_DELAY)))),
                ),
                replicaOptions = { checkInterval = 100.milliseconds },
            ) { database ->
                withTimeout(5.seconds) {
                    while (database.readsReplica() != Outcome.Success(1)) delay(20.milliseconds)
                }
            }
        }

        test("keeps reads from a replica that is down, not in recovery or answers nothing") {
            val replays = listOf(
                FakeAnswer(failure = sqlFailure("57P01")),
                FakeAnswer(rows = listOf(mapOf(POSITION to null, DELAY to null))),
                FakeAnswer(),
            )
            replays.forEach { replay ->
                scripted(
                    this,
                    replicas = listOf(answering(replay)),
                    replicaOptions = { checkInterval = 100.milliseconds },
                ) { database ->
                    delay(300.milliseconds)
                    database.readsReplica() shouldBe Outcome.Failure(DatabaseFailure.NoReplica)
                }
            }
        }
    }
})
