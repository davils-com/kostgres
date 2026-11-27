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

import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.fixture.Cluster
import com.davils.kostgres.core.replica.Position
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.replica.ReplicaBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val MAX_LAG: Long = 1_000
private const val LAGGING: Long = 2_000
private const val STALE_CHECKS: Int = 3
private val REPLAYED: Position = Position(100)
private val AHEAD: Position = Position(200)

private fun serving(
    replayed: Position = REPLAYED,
    lag: Long = 0,
    checkedAt: TimeMark? = TimeSource.Monotonic.markNow(),
): NodeStatus = NodeStatus(
    isReachable = true,
    isReplica = true,
    replayed = replayed,
    lag = lag,
    delay = 0.seconds,
    isChecked = true,
    checkedAt = checkedAt,
)

private fun nodeOf(route: Route): Node = (route as Route.To).node

private fun behind(delay: Duration?): NodeStatus = NodeStatus(
    isReachable = true,
    isReplica = true,
    lag = 1,
    delay = delay,
    isChecked = true,
    checkedAt = TimeSource.Monotonic.markNow(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class RouterTest : FunSpec({
    context("a call that writes or asks for the primary") {
        test("goes to the primary") {
            runTest {
                val cluster = Cluster(statuses = listOf(serving()), maxLag = MAX_LAG)

                nodeOf(cluster.router.route(false, ReadPreference.ReplicaPreferred, null)) shouldBeSameInstanceAs
                    cluster.primary
                nodeOf(cluster.router.route(true, ReadPreference.Primary, null)) shouldBeSameInstanceAs cluster.primary
            }
        }
    }

    context("a read that prefers a replica") {
        test("goes to the replicas in turn") {
            runTest {
                val cluster = Cluster(statuses = listOf(serving(), serving()), maxLag = MAX_LAG)
                val first = nodeOf(cluster.router.route(true, ReadPreference.ReplicaPreferred, null))
                val second = nodeOf(cluster.router.route(true, ReadPreference.ReplicaPreferred, null))

                setOf(first, second) shouldBe cluster.replicas.toSet()
            }
        }

        test("falls back to the primary when no replica serves") {
            runTest {
                val cluster = Cluster(statuses = listOf(serving(lag = LAGGING)), maxLag = MAX_LAG)

                nodeOf(cluster.router.route(true, ReadPreference.ReplicaPreferred, null)) shouldBeSameInstanceAs
                    cluster.primary
            }
        }

        test("goes to the primary after a commit whose position is unknown") {
            runTest {
                val cluster = Cluster(statuses = listOf(serving()), maxLag = MAX_LAG)

                nodeOf(
                    cluster.router.route(true, ReadPreference.ReplicaPreferred, Position.UNKNOWN),
                ) shouldBeSameInstanceAs
                    cluster.primary
            }
        }
    }

    context("a read that only goes to a replica") {
        test("fails without a serving replica") {
            runTest {
                val cluster = Cluster(
                    statuses = listOf(NodeStatus(isReachable = false, isChecked = true)),
                    maxLag = MAX_LAG,
                )

                cluster.router.route(
                    true,
                    ReadPreference.ReplicaOnly,
                    null,
                ) shouldBe Route.Refused(DatabaseFailure.NoReplica)
            }
        }
    }

    context("a read after a position") {
        test("waits for a replica to catch up within the catch-up timeout") {
            runTest {
                val cluster = Cluster(statuses = listOf(serving()), maxLag = MAX_LAG) { catchUpTimeout = 5.seconds }
                val routed = async { cluster.router.route(true, ReadPreference.ReplicaOnly, AHEAD) }
                runCurrent()
                cluster.replicas.single().report(serving(replayed = AHEAD))
                advanceTimeBy(1.seconds)

                nodeOf(routed.await()) shouldBeSameInstanceAs cluster.replicas.single()
            }
        }

        test("gives up on a replica that does not catch up in time") {
            runTest {
                val cluster = Cluster(statuses = listOf(serving()), maxLag = MAX_LAG) { catchUpTimeout = 1.seconds }
                val routed = async { cluster.router.route(true, ReadPreference.ReplicaOnly, AHEAD) }
                advanceTimeBy(2.seconds)

                routed.await() shouldBe Route.Refused(DatabaseFailure.NoReplica)
            }
        }

        test("waits no longer than the deadline of the transaction allows") {
            runTest {
                val cluster = Cluster(statuses = listOf(serving()), maxLag = MAX_LAG) { catchUpTimeout = 5.seconds }
                val routed = async {
                    cluster.router.route(
                        isReadOnly = true,
                        preference = ReadPreference.ReplicaOnly,
                        after = AHEAD,
                        limit = 1.seconds,
                    )
                }
                advanceTimeBy(2.seconds)

                routed.isCompleted shouldBe true
                routed.await() shouldBe Route.Refused(DatabaseFailure.NoReplica)
            }
        }
    }

    context("whether a replica serves") {
        test("depends on its lag, its delay and whether it was reached") {
            val router = Cluster(statuses = listOf(serving()), maxLag = MAX_LAG).router

            router.isServing(serving()) shouldBe true
            router.isServing(serving(lag = LAGGING)) shouldBe false
            router.isServing(NodeStatus(isReachable = true, isReplica = true, lag = null)) shouldBe false
            router.isServing(NodeStatus(isReachable = false, isReplica = true, lag = 0)) shouldBe false
            router.isServing(NodeStatus(isReachable = true, isReplica = false, lag = 0)) shouldBe false
            router.isServing(behind(delay = 5.seconds)) shouldBe false
            router.isServing(behind(delay = null)) shouldBe false
            router.isServing(behind(delay = 1.seconds)) shouldBe true
            router.isServing(serving(replayed = REPLAYED), after = AHEAD) shouldBe false
            router.isServing(NodeStatus(isReachable = true, isReplica = true, lag = 0), after = AHEAD) shouldBe false
        }

        test("ends when its last check is older than three intervals") {
            val router = Cluster(statuses = listOf(serving()), maxLag = MAX_LAG).router
            val clock = TestTimeSource()
            val checked = serving(checkedAt = clock.markNow())

            clock += ReplicaBuilder.DEFAULT_CHECK_INTERVAL * STALE_CHECKS
            router.isServing(checked) shouldBe true
            clock += 1.seconds
            router.isServing(checked) shouldBe false
            router.isServing(serving(checkedAt = null)) shouldBe false
        }
    }
})
