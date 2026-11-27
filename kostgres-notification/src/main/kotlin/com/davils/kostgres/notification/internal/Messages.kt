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

package com.davils.kostgres.notification.internal

import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.notification.Notification
import org.postgresql.PGNotification

internal fun messagesOf(notifications: Array<PGNotification>, wakeup: Identifier): List<Notification.Message> =
    notifications.mapNotNull { notification ->
        Identifier.parseOrNull(notification.name)?.let { channel -> messageOf(channel, notification, wakeup) }
    }

private fun messageOf(channel: Identifier, notification: PGNotification, wakeup: Identifier): Notification.Message? {
    val message = Notification.Message(channel, notification.parameter, notification.pid)
    return message.takeIf { channel != wakeup }
}
