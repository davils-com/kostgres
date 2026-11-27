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

package com.davils.kostgres.core.internal.validation

import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.ViolationCodes
import kotlin.reflect.KProperty
import kotlin.reflect.KProperty0
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val FIRST_PRINTABLE: Char = ' '
private const val LAST_PRINTABLE: Char = '~'

internal fun ValidationScope.positive(property: KProperty<*>, duration: Duration) {
    if (duration.isPositive() && duration.isFinite()) return
    fail(property, "must be positive and finite", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.wholeSeconds(property: KProperty<*>, duration: Duration) {
    val isWhole = duration.isFinite() && duration == duration.inWholeSeconds.seconds
    if (isWhole && duration.isPositive()) return
    fail(property, "must be whole seconds of at least one", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.atLeast(property: KProperty<*>, duration: Duration, minimum: Duration) {
    if (duration >= minimum && duration.isFinite()) return
    fail(property, "must be finite and at least $minimum", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.within(property: KProperty<*>, value: Int, range: IntRange) {
    if (value in range) return
    fail(property, "must be between ${range.first} and ${range.last}", ViolationCodes.INVALID_SIZE)
}

internal fun ValidationScope.shorter(property: KProperty<*>, duration: Duration, limit: KProperty0<Duration>) {
    if (duration < limit.get()) return
    fail(property, "must be shorter than ${limit.name}", ViolationCodes.TIMEOUT_ORDER)
}

internal fun ValidationScope.notLonger(property: KProperty<*>, duration: Duration, limit: KProperty0<Duration>) {
    if (duration <= limit.get()) return
    fail(property, "must not be longer than ${limit.name}", ViolationCodes.TIMEOUT_ORDER)
}

internal fun ValidationScope.applicationName(property: KProperty<*>, name: String, maxLength: Int) {
    val isPrintable = name.all { character -> character in FIRST_PRINTABLE..LAST_PRINTABLE }
    val isShaped = name.length in 1..maxLength && name.first() != FIRST_PRINTABLE
    if (isPrintable && isShaped) return
    fail(property, "must be 1 to $maxLength printable ASCII characters", ViolationCodes.INVALID_NAME)
}

internal fun isApplicationName(name: String, maxLength: Int): Boolean {
    val isPrintable = name.all { character -> character in FIRST_PRINTABLE..LAST_PRINTABLE }
    return isPrintable && name.length in 1..maxLength && name.first() != FIRST_PRINTABLE
}
