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

package com.davils.kostgres.notification

/**
 * Where the listener of a [Notifier] stands.
 *
 * @since 1.0.0
 */
public enum class NotifierState {
    /**
     * Nobody listens, so the listener holds no connection.
     *
     * @since 1.0.0
     */
    Idle,

    /**
     * The listener opens its connection.
     *
     * @since 1.0.0
     */
    Connecting,

    /**
     * The listener holds its connection and delivers notifications.
     *
     * @since 1.0.0
     */
    Listening,

    /**
     * The listener lost its connection and opens a new one after a backoff.
     *
     * @since 1.0.0
     */
    Reconnecting,

    /**
     * The notifier was closed for good.
     *
     * @since 1.0.0
     */
    Closed,
}
