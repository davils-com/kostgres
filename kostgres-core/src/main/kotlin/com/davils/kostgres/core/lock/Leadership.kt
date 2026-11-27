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

package com.davils.kostgres.core.lock

/**
 * Where a process stands in a leader election of [com.davils.kostgres.core.Database.leader].
 *
 * @since 1.0.0
 */
public enum class Leadership {
    /**
     * The process competes but does not lead: another process holds the lock, or the connection of this process was
     * lost and it tries again after a backoff.
     *
     * @since 1.0.0
     */
    Candidate,

    /**
     * The process holds the lock of the election on a connection of its own and leads. It stops leading as soon as a
     * heartbeat finds that connection broken; until then, a leader that lost its connection without noticing may
     * still believe it leads for up to one heartbeat plus the socket timeout, so work that must never run twice is
     * fenced by the database as well.
     *
     * @since 1.0.0
     */
    Leader,

    /**
     * The process left the election for good: the scope of the election ended or the database was closed.
     *
     * @since 1.0.0
     */
    Resigned,
}
