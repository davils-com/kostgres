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

package com.davils.kostgres.core

/**
 * Where a database is in its life.
 *
 * @since 1.0.0
 */
public enum class DatabaseState {
    /**
     * The database was built and has not reached its primary yet; it opens connections on demand.
     *
     * @since 1.0.0
     */
    Created,

    /**
     * The database reached and checked its primary.
     *
     * @since 1.0.0
     */
    Ready,

    /**
     * The database was closed; every call fails with `Closed`.
     *
     * @since 1.0.0
     */
    Closed,
}
