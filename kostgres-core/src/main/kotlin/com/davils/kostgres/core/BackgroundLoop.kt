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

package com.davils.kostgres.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted

/**
 * The reports of one loop that runs in the background of a database, created by [Background.loop]. A loop that keeps
 * failing is reported once, and again only after a round succeeded in between. It is used by the one coroutine of its
 * loop.
 *
 * @since 2.0.0
 */
@DavilsInternal
public class BackgroundLoop internal constructor(private val report: (Throwable) -> Unit) {
    private var isFailing: Boolean = false

    /**
     * Runs one round of the loop and reports what it throws, unless the round before failed as well.
     *
     * @param T the type of the result.
     * @param round the round.
     * @return the result of [round], or what it threw.
     * @throws kotlinx.coroutines.CancellationException if the calling coroutine is cancelled.
     * @since 2.0.0
     */
    public suspend fun <T> attempt(round: suspend () -> T): Result<T> {
        val result = attempted { round() }
        val cause = result.exceptionOrNull()
        if (cause != null && !isFailing) report(cause)
        isFailing = cause != null
        return result
    }
}
