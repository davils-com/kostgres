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

package com.davils.kostgres.testing.transaction

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.testing.transaction.internal.Answer
import kotlinx.io.bytestring.ByteString

/**
 * Describes what a scripted statement answers.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AnswerBuilder internal constructor() {
    private var rows: List<Map<String, Any?>> = emptyList()
    private var affected: Long = 0
    private var failure: DatabaseFailure? = null
    private var data: ByteString = ByteString()

    /**
     * How many times the answer is given before the next matching answer of the script takes over; every time by
     * default.
     *
     * @since 1.0.0
     */
    public var times: Int = Int.MAX_VALUE
        set(value) {
            require(value > 0) { "An answer is given at least once" }
            field = value
        }

    /**
     * Answers a query with [rows], each a map from the name of a column to its value as a row reads it, such as a
     * `Long` for a `bigint`.
     *
     * @param rows the rows.
     * @since 1.0.0
     */
    public fun rows(vararg rows: Map<String, Any?>) {
        this.rows = rows.toList()
    }

    /**
     * Answers a statement that writes, a row of a batch or a `COPY` with [count] rows.
     *
     * @param count how many rows the statement touched.
     * @since 1.0.0
     */
    public fun affected(count: Long) {
        affected = count
    }

    /**
     * Answers with [failure], which also marks the transaction as failed, as the server does: it rolls back unless
     * a savepoint around the statement catches the failure.
     *
     * @param failure the failure.
     * @since 1.0.0
     */
    public fun fail(failure: DatabaseFailure) {
        this.failure = failure
    }

    /**
     * Answers a `COPY ... TO STDOUT` with [data].
     *
     * @param data the bytes the copy writes.
     * @since 1.0.0
     */
    public fun data(data: ByteArray) {
        this.data = ByteString(data)
    }

    internal fun build(): Answer =
        Answer(rows = rows, affected = affected, failure = failure, data = data, times = times)
}
