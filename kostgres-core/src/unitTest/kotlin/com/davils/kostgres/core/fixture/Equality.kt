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

package com.davils.kostgres.core.fixture

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotBeBlank

internal fun <T : Any> checkEquality(make: () -> T, vararg differing: T) {
    val first = make()
    val second = make()
    first shouldBe second
    first.hashCode() shouldBe second.hashCode()
    first.equals(Any()) shouldBe false
    first shouldNotBe null
    first.toString().shouldNotBeBlank()
    differing.forEach { other -> first shouldNotBe other }
}
