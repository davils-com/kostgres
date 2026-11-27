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

package com.davils.kostgres.core.tls

/**
 * Whether the SCRAM exchange is bound to the TLS session, so a server cannot relay it to another one.
 *
 * @property driverValue the value of the `channelBinding` property of the driver.
 * @since 1.0.0
 */
public enum class ChannelBinding(internal val driverValue: String) {
    /**
     * The exchange is never bound.
     *
     * @since 1.0.0
     */
    Disable("disable"),

    /**
     * The exchange is bound whenever the server offers it; the default.
     *
     * @since 1.0.0
     */
    Prefer("prefer"),

    /**
     * The exchange must be bound, and a server that does not offer it is refused.
     *
     * @since 1.0.0
     */
    Require("require"),
}
