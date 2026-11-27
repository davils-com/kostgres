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

package com.davils.kostgres.core.internal.resilience

import com.davils.kontinuity.bulkhead.Bulkhead
import com.davils.kontinuity.bulkhead.BulkheadFullException
import com.davils.kontinuity.bulkhead.bulkhead
import com.davils.kontinuity.circuitbreaker.CallNotPermittedException
import com.davils.kontinuity.circuitbreaker.CircuitBreaker
import com.davils.kontinuity.circuitbreaker.circuitBreaker
import com.davils.kontinuity.circuitbreaker.circuitBreakerConfig
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.Stage
import com.davils.kontinuity.retry.Retry
import com.davils.kontinuity.retry.retry
import com.davils.kontinuity.retry.retryConfig
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.RejectionKind
import com.davils.kostgres.core.resilience.ResilienceConfiguration

internal class Guard(configuration: ResilienceConfiguration, name: String, environment: Environment) {
    private val retrying: Retry = retry(
        name = "$name.transactions",
        config = retryConfig {
            maxAttempts = configuration.attempts
            backoff = configuration.backoff
            failures { ignoreIf { true } }
            results { failIf<Attempt.Failed> { attempt -> attempt.isRetryable } }
        },
        environment = environment,
    )

    val breaker: CircuitBreaker? = configuration.circuitBreaker?.let { base ->
        circuitBreaker(
            name = "$name.server",
            config = circuitBreakerConfig(base) {
                failures { ignoreIf { true } }
                results { failIf<Attempt.Failed> { attempt -> attempt.isServerFault } }
            },
            environment = environment,
        )
    }

    private val bulkhead: Bulkhead? = configuration.bulkhead?.let { config ->
        bulkhead(name = "$name.transactions", config = config, environment = environment)
    }

    private val protections: List<Stage> = listOfNotNull(breaker, bulkhead)

    suspend fun <T> run(isRetried: Boolean, block: suspend () -> Attempt<T>): Outcome<T, DatabaseFailure> {
        val attempt = try {
            guarded(isRetried, block)
        } catch (_: CallNotPermittedException) {
            rejected(RejectionKind.CircuitOpen)
        } catch (_: BulkheadFullException) {
            rejected(RejectionKind.Saturated)
        }
        return when (attempt) {
            is Attempt.Succeeded -> Outcome.Success(attempt.value)
            is Attempt.Failed -> Outcome.Failure(attempt.failure)
        }
    }

    private suspend fun <T> guarded(isRetried: Boolean, block: suspend () -> Attempt<T>): Attempt<T> {
        val protected = protections.foldRight(block) { stage, inner -> { stage.execute(inner) } }
        if (!isRetried) return protected()
        return retrying.execute(protected)
    }

    private fun rejected(kind: RejectionKind): Attempt.Failed =
        Attempt.Failed(DatabaseFailure.Rejected(kind), isReplayable = false)
}
