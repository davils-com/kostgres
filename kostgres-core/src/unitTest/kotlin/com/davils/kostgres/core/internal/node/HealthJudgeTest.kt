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

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kontinuity.circuitbreaker.CircuitState
import com.davils.kontinuity.circuitbreaker.circuitBreaker
import com.davils.kostgres.core.fixture.Cluster
import com.davils.kostgres.core.fixture.FixedClock
import com.davils.kostgres.core.fixture.TlsContexts
import com.davils.kostgres.core.fixture.nodeOf
import com.davils.krypt.tls.TlsContext
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val MAX_LAG: Long = 1_024

private fun notAfter(context: TlsContext): Instant {
    val identity = context.keyManager.identities.first()
    return identity.certificate.notAfter
}

private fun judge(
    cluster: Cluster = Cluster(statuses = emptyList(), maxLag = MAX_LAG),
    isBreakerOpen: Boolean = false,
    tls: TlsContext? = null,
    clock: Clock = Clock.System,
    primary: Node = cluster.primary,
): HealthJudge {
    val breaker = circuitBreaker("unit")
    if (isBreakerOpen) breaker.transitionTo(CircuitState.ForcedOpen)
    return HealthJudge(
        primary = primary,
        replicas = cluster.replicas,
        router = cluster.router,
        breaker = breaker,
        tls = tls,
        clock = clock,
    )
}

class HealthJudgeTest : FunSpec({
    context("the health of a database") {
        test("is up while the primary answers and nothing is short") {
            judge().judged(isClosed = false) shouldBe Health.Up
            judge(tls = TlsContexts.client).judged(isClosed = false) shouldBe Health.Up
            HealthJudge(
                primary = nodeOf("primary", isPrimary = true),
                replicas = emptyList(),
                router = Cluster(statuses = emptyList(), maxLag = MAX_LAG).router,
                breaker = null,
                tls = null,
                clock = Clock.System,
            ).judged(isClosed = false) shouldBe Health.Up
        }

        test("is down once closed, with an unreachable primary or an expired certificate") {
            judge().judged(isClosed = true) shouldBe Health.down(ReasonCode.Reported)
            val unreachable = nodeOf("primary", isPrimary = true, status = NodeStatus(isReachable = false))
            judge(primary = unreachable).judged(isClosed = false) shouldBe Health.down(ReasonCode.CheckFailed)
            val mutual = TlsContexts.mutual
            val expired = FixedClock(notAfter(mutual) + 1.seconds)
            judge(tls = mutual, clock = expired).judged(isClosed = false) shouldBe Health.down(ReasonCode.CheckFailed)
        }

        test("is degraded with an open breaker, a replica that stopped serving or a certificate about to expire") {
            val degraded = Health.degraded(ReasonCode.StateMatched)
            judge(isBreakerOpen = true).judged(isClosed = false) shouldBe degraded
            val short = Cluster(statuses = listOf(NodeStatus(isReplica = true, isChecked = true)), maxLag = MAX_LAG)
            judge(cluster = short).judged(isClosed = false) shouldBe degraded
            val unchecked = Cluster(statuses = listOf(NodeStatus(isReplica = true)), maxLag = MAX_LAG)
            judge(cluster = unchecked).judged(isClosed = false) shouldBe Health.Up
            val mutual = TlsContexts.mutual
            val expiring = FixedClock(notAfter(mutual) - 1.days)
            judge(tls = mutual, clock = expiring).judged(isClosed = false) shouldBe degraded
        }
    }
})
