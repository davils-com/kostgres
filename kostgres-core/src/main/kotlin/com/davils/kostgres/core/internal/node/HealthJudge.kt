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
import com.davils.kontinuity.circuitbreaker.CircuitBreaker
import com.davils.krypt.tls.TlsContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

internal class HealthJudge(
    private val primary: Node,
    private val replicas: List<Node>,
    private val router: Router,
    private val breaker: CircuitBreaker?,
    private val tls: TlsContext?,
    private val clock: Clock,
) {
    fun judged(isClosed: Boolean): Health {
        val expiry = certificateExpiry()
        val now = clock.now()
        val isExpired = expiry != null && expiry <= now
        if (isClosed || isExpired || !primary.isReachable) return Health.down(reasonOf(isClosed))
        val isBreakerOpen = breaker != null && !breaker.state.isPermitting
        val isReplicaShort = replicas.any { replica -> isShort(replica.status.value) }
        val isExpiring = expiry != null && expiry - EXPIRY_WARNING <= now
        val isDegraded = isBreakerOpen || isReplicaShort || isExpiring
        return Health.degraded(ReasonCode.StateMatched).takeIf { isDegraded } ?: Health.Up
    }

    private fun isShort(status: NodeStatus): Boolean = status.isChecked && !router.isServing(status)

    private fun certificateExpiry(): Instant? {
        val context = tls ?: return null
        return context.keyManager.identities.minOfOrNull { identity -> identity.certificate.notAfter }
    }

    private fun reasonOf(isClosed: Boolean): ReasonCode {
        if (isClosed) return ReasonCode.Reported
        return ReasonCode.CheckFailed
    }

    private companion object {
        private val EXPIRY_WARNING: Duration = 14.days
    }
}
