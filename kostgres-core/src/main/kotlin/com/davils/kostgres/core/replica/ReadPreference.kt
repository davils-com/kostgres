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

package com.davils.kostgres.core.replica

/**
 * Where a transaction that only reads runs.
 *
 * @since 1.0.0
 */
public enum class ReadPreference {
    /**
     * On the primary, like every transaction that writes; the default.
     *
     * @since 1.0.0
     */
    Primary,

    /**
     * On a replica that is current enough, and on the primary when none is.
     *
     * @since 1.0.0
     */
    ReplicaPreferred,

    /**
     * On a replica that is current enough, and failing with `NoReplica` when none is.
     *
     * @since 1.0.0
     */
    ReplicaOnly,
}
