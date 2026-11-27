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

package com.davils.kostgres.core.failure

/**
 * Why a call could not join the transaction it ran inside.
 *
 * @since 1.0.0
 */
public enum class IncompatibleReason {
    /**
     * A call that writes ran inside a transaction that only reads.
     *
     * @since 1.0.0
     */
    WriteInRead,

    /**
     * A call asked for a stricter isolation than the transaction it joined runs with.
     *
     * @since 1.0.0
     */
    StricterIsolation,

    /**
     * A call reached a transaction that had already ended, such as from a coroutine or a flow that outlived the block
     * of the transaction. The call never touches the connection, which may already serve another transaction.
     *
     * @since 1.0.0
     */
    Ended,
}
