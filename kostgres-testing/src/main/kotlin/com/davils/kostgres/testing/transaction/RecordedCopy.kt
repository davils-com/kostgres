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

import com.davils.kostgres.core.copy.CopyStatement

/**
 * A `COPY` a transaction of [ScriptedTransactions] ran.
 *
 * @property statement the statement.
 * @property isIn whether the rows went into the table rather than out of it.
 * @since 1.0.0
 */
public class RecordedCopy internal constructor(
    public val statement: CopyStatement,
    public val isIn: Boolean,
    data: ByteArray,
) {
    private val bytes: ByteArray = data.copyOf()

    /**
     * A copy of the bytes that went into the table or out of it.
     *
     * @since 1.0.0
     */
    public val data: ByteArray get() = bytes.copyOf()

    override fun toString(): String = "RecordedCopy(table=${statement.table}, isIn=$isIn, size=${bytes.size})"
}
