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

import com.davils.kostgres.core.name.Identifier

/**
 * What a subscription of [Notifier.listen] receives.
 *
 * @since 1.0.0
 */
public sealed interface Notification {
    /**
     * The subscription listens now; every notification sent from here on reaches it.
     *
     * @since 1.0.0
     */
    public data object Subscribed : Notification

    /**
     * The connection of the listener was lost and is back; notifications sent while it was lost are gone.
     *
     * @since 1.0.0
     */
    public data object Reconnected : Notification

    /**
     * The subscription did not keep up and [missed] notifications were dropped for it.
     *
     * @property missed how many notifications it missed.
     * @since 1.0.0
     */
    public class Lagged(public val missed: Long) : Notification {
        override fun equals(other: Any?): Boolean = other is Lagged && other.missed == missed

        override fun hashCode(): Int = missed.hashCode()

        override fun toString(): String = "Lagged(missed=$missed)"
    }

    /**
     * A notification of a channel. Its payload comes from whoever sent it and is untrusted text.
     *
     * @property channel the channel.
     * @property payload the payload, empty if none was sent.
     * @property origin the process id of the backend that sent it.
     * @since 1.0.0
     */
    public class Message(public val channel: Identifier, public val payload: String, public val origin: Int) :
        Notification {
        override fun equals(other: Any?): Boolean =
            other is Message && other.channel == channel && other.payload == payload && other.origin == origin

        override fun hashCode(): Int = listOf(channel, payload, origin).hashCode()

        override fun toString(): String = "Message(channel=$channel, origin=$origin)"
    }
}
