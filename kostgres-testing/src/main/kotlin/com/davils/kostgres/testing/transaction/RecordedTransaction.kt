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

import com.davils.kostgres.core.lock.LockKey

/**
 * A transaction [ScriptedTransactions] ran, with what it did.
 *
 * @property isReadOnly whether it was opened to read only.
 * @property end how it ended.
 * @property statements the statements it ran, in order, also those of a savepoint that rolled back.
 * @property copies the `COPY` statements it ran, in order.
 * @property locks the advisory locks it took or tried, in order.
 * @since 1.0.0
 */
public class RecordedTransaction internal constructor(
    public val isReadOnly: Boolean,
    public val end: TransactionEnd,
    public val statements: List<RecordedStatement>,
    public val copies: List<RecordedCopy>,
    public val locks: List<LockKey>,
) {
    override fun toString(): String =
        "RecordedTransaction(isReadOnly=$isReadOnly, end=$end, statements=${statements.size})"
}
