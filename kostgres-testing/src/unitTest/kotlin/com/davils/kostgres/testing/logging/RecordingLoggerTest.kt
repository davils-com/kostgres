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

package com.davils.kostgres.testing.logging

import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.info
import com.davils.kore.kheck.record.LogEvent
import com.davils.kore.kheck.record.LogValue
import com.davils.kore.kheck.warn
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain

private const val FIRST: String = "first"
private const val SECOND: String = "second"
private const val MESSAGE: String = "message"

class RecordingLoggerTest : FunSpec({
    context("a recording logger") {
        test("keeps every record of itself and its children in order, with their names") {
            val logger = RecordingLogger()
            logger.name shouldBe LoggerName.ROOT
            logger.isEnabled(LogLevel.Trace) shouldBe true
            val child = logger.child("kostgres").child("pool")
            child.name shouldBe LoggerName("kostgres.pool")
            logger.info { FIRST }
            child.warn {
                field(name = "count", value = 2)
                SECOND
            }
            logger.records.map { record -> record.message } shouldContainExactly listOf(FIRST, SECOND)
            val second = logger.records.last()
            second.logger shouldBe LoggerName("kostgres.pool")
            second.level shouldBe LogLevel.Warn
            second.fields["count"] shouldBe LogValue.Integer(2L)
            logger.toString() shouldContain "records=2"
        }

        test("hands out records that do not change afterwards") {
            val logger = RecordingLogger()
            logger.info { FIRST }
            val taken = logger.records
            logger.info { SECOND }
            taken.size shouldBe 1
        }
    }

    context("a logged record") {
        test("is compared by its logger, its level and its event") {
            val event = LogEvent(MESSAGE)
            val record = LoggedRecord(LoggerName("a"), LogLevel.Info, event)
            record shouldBe LoggedRecord(LoggerName("a"), LogLevel.Info, LogEvent(MESSAGE))
            record.hashCode() shouldBe LoggedRecord(LoggerName("a"), LogLevel.Info, LogEvent(MESSAGE)).hashCode()
            record shouldNotBe LoggedRecord(LoggerName("b"), LogLevel.Info, event)
            record shouldNotBe LoggedRecord(LoggerName("a"), LogLevel.Warn, event)
            record shouldNotBe LoggedRecord(LoggerName("a"), LogLevel.Info, LogEvent("other"))
            record.equals(MESSAGE) shouldBe false
            record.toString() shouldContain "level=Info"
        }
    }
})
