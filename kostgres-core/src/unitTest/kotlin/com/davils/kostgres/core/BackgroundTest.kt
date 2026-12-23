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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.core

import com.davils.knot.failure.FailureHandler
import com.davils.knot.failure.FailureOrigin
import com.davils.knot.failure.UnexpectedFailure
import com.davils.knot.failure.failures
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.record.LogValue
import com.davils.kostgres.core.fixture.BrokenLogger
import com.davils.kostgres.core.fixture.BrokenTimeSource
import com.davils.kostgres.core.fixture.DATABASE
import com.davils.kostgres.core.fixture.FakeAnswer
import com.davils.kostgres.core.fixture.LockServer
import com.davils.kostgres.core.fixture.ScriptedPool
import com.davils.kostgres.core.fixture.ScriptedSession
import com.davils.kostgres.core.fixture.fakeConnection
import com.davils.kostgres.core.fixture.scripted
import com.davils.kostgres.core.lock.Leadership
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.testing.logging.LoggedRecord
import com.davils.kostgres.testing.logging.RecordingLogger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val MESSAGE: String = "duplicate key (email)=(jane@example.com)"
private const val ROUNDS: Int = 3
private const val LOOP: String = "sample"
private const val UNEXPECTED: String = "a loop of the database failed unexpectedly"
private val SETTLED = 20.seconds

private suspend fun handled(block: suspend (FailureHandler, CoroutineScope) -> Unit) {
    val scope = CoroutineScope(Job())
    val handler = failures(scope)
    try {
        block(handler, scope)
    } finally {
        handler.close()
        scope.cancel()
    }
}

private suspend fun awaited(condition: () -> Boolean) {
    withTimeout(SETTLED) {
        while (!condition()) delay(10.milliseconds)
    }
}

private fun RecordingLogger.unexpected(loop: String): List<LoggedRecord> =
    records.filter { record -> record.message == UNEXPECTED && record.fields["loop"] == LogValue.Text(loop) }

private fun answering(vararg columns: Pair<String, Any?>): ScriptedPool = ScriptedPool {
    ScriptedSession(connection = fakeConnection { FakeAnswer(rows = listOf(mapOf(*columns))) })
}

class BackgroundTest : FunSpec({
    context("a loop in the background") {
        test("logs the kind of an unexpected failure and hands the failure itself to the handler") {
            handled { handler, scope ->
                val logger = RecordingLogger()
                val background = Background(database = DATABASE, logger = logger, failures = handler)
                val cause = IllegalStateException(MESSAGE)
                val submitted = scope.async { handler.failures.first() }
                delay(50.milliseconds)

                val loop = background.loop(LOOP)
                loop.attempt { throw cause }.exceptionOrNull() shouldBe cause

                val failure: UnexpectedFailure = withTimeout(SETTLED) { submitted.await() }
                failure.cause shouldBe cause
                failure.origin shouldBe FailureOrigin.Component(kind = "postgres-sample", name = DATABASE)
                val record = logger.records.single()
                record.level shouldBe LogLevel.Error
                record.logger.value shouldBe "kostgres.background"
                record.message shouldBe UNEXPECTED
                record.event.cause shouldBe null
                record.fields shouldBe mapOf(
                    "database" to LogValue.Text(DATABASE),
                    "loop" to LogValue.Text(LOOP),
                    "error" to LogValue.Text("java.lang.IllegalStateException"),
                )
            }
        }

        test("reports a failure that lasts once, and the next one after a round succeeded") {
            val reported = mutableListOf<Throwable>()
            val loop = BackgroundLoop { cause -> reported += cause }

            repeat(ROUNDS) { loop.attempt { error(MESSAGE) }.isFailure shouldBe true }
            reported.size shouldBe 1
            loop.attempt { 1 }.getOrNull() shouldBe 1
            loop.attempt { error(MESSAGE) }.isFailure shouldBe true
            reported.size shouldBe 2
        }

        test("goes on when the logger throws and without a failure handler") {
            handled { handler, _ ->
                val broken = Background(database = DATABASE, logger = BrokenLogger, failures = handler)
                broken.loop(LOOP).attempt { error(MESSAGE) }.isFailure shouldBe true
                handler.metrics().reported shouldBe 1

                val silent = Background(database = DATABASE, logger = Logger.None, failures = null)
                silent.loop(LOOP).attempt { error(MESSAGE) }.isFailure shouldBe true
            }
        }
    }

    context("a database") {
        test("writes its logs without an event bus and needs neither a logger nor a handler") {
            val logger = RecordingLogger()
            scripted(this, configure = { this.logger = logger }) { database ->
                database.configuration.logger shouldBe logger
                database.configuration.failures shouldBe null
                database.close()
            }
            logger.records.map { record -> record.message } shouldBe listOf("closed the database")
        }

        test("reports a check of the replicas that fails unexpectedly and keeps checking") {
            handled { handler, _ ->
                val logger = RecordingLogger()
                val primary = answering("position" to "0/20")
                val replica = answering("position" to "0/18", "delay" to 5L)
                val time = BrokenTimeSource(MESSAGE)
                scripted(
                    scope = this,
                    primary = primary,
                    replicas = listOf(replica),
                    replicaOptions = { checkInterval = 100.milliseconds },
                    configure = {
                        this.logger = logger
                        telemetry { timeSource = time }
                        failures = handler
                    },
                ) {
                    time.isBroken = true
                    awaited { logger.unexpected("replica-monitor").isNotEmpty() }
                    time.isBroken = false
                    val checked = primary.sessions.size
                    awaited { primary.sessions.size > checked }
                    logger.unexpected("replica-monitor").size shouldBe 1
                    handler.metrics().reported shouldBe 1
                }
                logger.records.none { record -> MESSAGE in record.toString() } shouldBe true
            }
        }

        test("reports an election that fails unexpectedly and still wins it") {
            handled { handler, scope ->
                val logger = RecordingLogger()
                val server = LockServer()
                val pool = ScriptedPool { ScriptedSession(connection = fakeConnection(server::answer)) }
                scripted(
                    scope = this,
                    primary = pool,
                    configure = {
                        this.logger = logger
                        failures = handler
                    },
                ) { database ->
                    delay(100.milliseconds)
                    pool.next { error(MESSAGE) }
                    val leader = database.leader(LockKey.of("jobs"), scope) { retry = 10.milliseconds }
                    val leadership = leader.shouldBeInstanceOf<Outcome.Success<StateFlow<Leadership>>>().value
                    withTimeout(SETTLED) { leadership.first { current -> current == Leadership.Leader } }
                    logger.unexpected("election").size shouldBe 1
                    logger.records.find { record -> record.message == "gained the leadership" } shouldNotBe null
                }
            }
        }
    }
})
