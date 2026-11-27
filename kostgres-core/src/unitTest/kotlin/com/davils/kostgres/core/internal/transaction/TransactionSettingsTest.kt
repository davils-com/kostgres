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

package com.davils.kostgres.core.internal.transaction

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

class TransactionSettingsTest : FunSpec({
    context("a limit of a transaction") {
        test("is sent in milliseconds between one and the largest value PostgreSQL takes") {
            TransactionSettings.of(5.seconds) shouldBe "5000"
            TransactionSettings.of(Duration.ZERO) shouldBe "1"
            TransactionSettings.of(30.days) shouldBe Int.MAX_VALUE.toString()
            TransactionSettings.of(Duration.INFINITE) shouldBe Int.MAX_VALUE.toString()
        }
    }
})
