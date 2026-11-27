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

package com.davils.kostgres.core.transaction

/**
 * The isolation level of a transaction, from the weakest to the strongest.
 *
 * @property sql the level as SQL names it.
 * @since 1.0.0
 */
public enum class Isolation(internal val sql: String) {
    /**
     * Every statement sees what was committed before it started; the default of PostgreSQL.
     *
     * @since 1.0.0
     */
    ReadCommitted("read committed"),

    /**
     * Every statement sees what was committed before the transaction started.
     *
     * @since 1.0.0
     */
    RepeatableRead("repeatable read"),

    /**
     * The transactions behave as if they ran one after another; a conflict fails one of them with a serialization
     * failure, which Kostgres retries.
     *
     * @since 1.0.0
     */
    Serializable("serializable"),
}
