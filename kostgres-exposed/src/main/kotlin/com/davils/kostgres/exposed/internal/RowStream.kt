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

package com.davils.kostgres.exposed.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kostgres.core.failure.DatabaseFailure
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

internal class RowStream<R>(capacity: Int) {
    private val rows = Channel<R>(capacity)

    fun feed(source: Sequence<R>) {
        val iterator = source.iterator()
        var isWanted = true
        while (isWanted && iterator.hasNext()) isWanted = rows.trySendBlocking(iterator.next()).isSuccess
    }

    suspend fun <T> drained(
        produce: suspend () -> Outcome<Unit, DatabaseFailure>,
        collect: suspend (Flow<R>) -> T,
    ): Outcome<T, DatabaseFailure> = coroutineScope {
        val producing = async { closing(produce) }
        val collected = try {
            collect(rows.receiveAsFlow())
        } finally {
            rows.cancel()
        }
        producing.await().map { collected }
    }

    private suspend fun closing(produce: suspend () -> Outcome<Unit, DatabaseFailure>): Outcome<Unit, DatabaseFailure> =
        try {
            produce()
        } finally {
            rows.close()
        }
}
