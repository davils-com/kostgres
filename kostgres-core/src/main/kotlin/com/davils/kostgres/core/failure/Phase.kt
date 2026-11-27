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
 * Where in the life of a transaction a failure happened, and what a broken connection in that phase means.
 *
 * @property classification what a broken connection in this phase says about trying again.
 * @since 1.0.0
 */
public enum class Phase(public val classification: FailureClass) {
    /**
     * Waiting for a connection of the pool.
     *
     * @since 1.0.0
     */
    Admission(FailureClass.Transient),

    /**
     * Opening a connection and logging in.
     *
     * @since 1.0.0
     */
    Connect(FailureClass.Transient),

    /**
     * Checking a new connection before it is handed out: the version of the server, its encoding and the rights of
     * the role.
     *
     * @since 1.0.0
     */
    Handshake(FailureClass.Transient),

    /**
     * Running the statements of a transaction, which the server rolls back when the connection breaks.
     *
     * @since 1.0.0
     */
    Execute(FailureClass.Transient),

    /**
     * Committing, where a broken connection leaves it unknown whether the transaction took effect.
     *
     * @since 1.0.0
     */
    Commit(FailureClass.Uncertain),
}
