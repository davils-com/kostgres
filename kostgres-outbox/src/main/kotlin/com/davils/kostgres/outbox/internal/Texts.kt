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

package com.davils.kostgres.outbox.internal

internal const val MAX_TEXT_LENGTH: Int = 200
internal const val MAX_PAYLOAD_BYTES: Int = 1024 * 1024

internal const val CONTROLS: String = """'[\u0001-\u001f\u007f-\u009f]'"""

internal fun isText(text: String, maxLength: Int): Boolean {
    val length = text.codePointCount(beginIndex = 0, endIndex = text.length)
    return length in 1..maxLength && text.codePoints().noneMatch(Character::isISOControl)
}
