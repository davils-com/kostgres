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
 * Which limit ran out.
 *
 * @property classification what running out of this limit says about trying again.
 * @since 1.0.0
 */
public enum class TimeoutKind(public val classification: FailureClass) {
    /**
     * No connection of the pool became free within the borrow timeout.
     *
     * @since 1.0.0
     */
    Borrow(FailureClass.Transient),

    /**
     * The server did not answer within the socket timeout of the connection.
     *
     * @since 1.0.0
     */
    Socket(FailureClass.Uncertain),

    /**
     * A statement ran longer than the statement timeout of its transaction; the server cancelled it. It is never
     * retried, because the same statement would most likely run as long again.
     *
     * @since 1.0.0
     */
    Statement(FailureClass.Permanent),

    /**
     * A lock was not granted within the lock timeout of its transaction.
     *
     * @since 1.0.0
     */
    Lock(FailureClass.Transient),

    /**
     * The transaction stayed idle longer than its idle timeout; the server ended the session.
     *
     * @since 1.0.0
     */
    IdleInTransaction(FailureClass.Permanent),

    /**
     * The transaction ran longer than its transaction timeout; the server ended the session.
     *
     * @since 1.0.0
     */
    Transaction(FailureClass.Permanent),

    /**
     * The deadline of the calling coroutine left no time for the work.
     *
     * @since 1.0.0
     */
    Deadline(FailureClass.Permanent),
}
