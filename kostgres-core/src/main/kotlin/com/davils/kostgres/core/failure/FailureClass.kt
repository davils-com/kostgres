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
 * What a failure says about trying the same work again.
 *
 * @since 1.0.0
 */
public enum class FailureClass {
    /**
     * The failure passes: the same work may succeed when it is tried again, such as after a serialization failure,
     * a deadlock or a lost connection before the commit.
     *
     * @since 1.0.0
     */
    Transient,

    /**
     * The failure stays: the same work fails again, such as after a unique violation or a syntax error.
     *
     * @since 1.0.0
     */
    Permanent,

    /**
     * Nobody knows whether the work took effect, such as when the connection broke while the commit was on its way.
     * Kostgres never repeats such work on its own.
     *
     * @since 1.0.0
     */
    Uncertain,
}
