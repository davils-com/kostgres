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

package com.davils.kostgres.migration

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldHaveLength
import io.kotest.matchers.string.shouldNotContain

private const val SCRIPT: String = "create table t (id bigint)"
private const val CHECKSUM_LENGTH: Int = 64
private const val TOO_LONG: Int = 129
private const val PREVIEW: Int = 8
private const val VERSION: String = "1.2"
private const val NAME: String = "init schema"
private const val FIRST: String = "first"

private fun refusing(text: String): String = "refuses '${text.take(PREVIEW)}'"

private val badVersions: List<String> = listOf("", "1.", ".1", "1..2", "v1", "1-2", "1".repeat(TOO_LONG))
private val badDescriptions: List<String> = listOf("", "semi;colon", "a".repeat(TOO_LONG), "slash/name")

class MigrationSourceTest : FunSpec({
    context("a migration") {
        withTests(nameFn = ::refusing, ts = badVersions) { version ->
            shouldThrow<IllegalArgumentException> { Migration(version = version, description = NAME, script = SCRIPT) }
        }

        withTests(nameFn = ::refusing, ts = badDescriptions) { text ->
            shouldThrow<IllegalArgumentException> { Migration(version = "1", description = text, script = SCRIPT) }
        }

        test("has a checksum of its script and is equal by its parts") {
            val migration = Migration(version = VERSION, description = NAME, script = SCRIPT)
            val same = Migration(version = VERSION, description = NAME, script = SCRIPT)

            migration.checksum shouldHaveLength CHECKSUM_LENGTH
            migration shouldBe same
            migration.hashCode() shouldBe same.hashCode()
            migration shouldNotBe Migration(version = VERSION, description = NAME, script = "$SCRIPT;")
            migration shouldNotBe Migration(version = "1.3", description = NAME, script = SCRIPT)
            migration shouldNotBe Migration(version = VERSION, description = "other", script = SCRIPT)
            migration.equals(SCRIPT) shouldBe false
            migration.toString() shouldNotContain SCRIPT
        }
    }

    context("a source in memory") {
        test("hands out its migrations and refuses a version twice") {
            val source = inMemory {
                sql(version = "1", description = FIRST) { SCRIPT }
                sql(version = "2", description = "second") { SCRIPT }
            }

            source.migrations().map(Migration::version) shouldBe listOf("1", "2")
            shouldThrow<IllegalArgumentException> {
                inMemory {
                    sql(version = "1", description = FIRST) { SCRIPT }
                    sql(version = "1", description = "again") { SCRIPT }
                }
            }
        }
    }

    context("a source on the class path") {
        test("reads a named resource with its version and description") {
            val loader = MigrationSourceTest::class.java.classLoader
            val listed = classpath(loader, listOf("db/V3_1__read_one.sql"))
            val read = listed.migrations().single()

            read.version shouldBe "3.1"
            read.description shouldBe "read one"
        }

        test("refuses a missing resource and a name that breaks the pattern") {
            val loader = MigrationSourceTest::class.java.classLoader

            shouldThrow<IllegalArgumentException> { classpath(loader, listOf("db/V9__missing.sql")).migrations() }
            shouldThrow<IllegalArgumentException> { classpath(loader, listOf("db/broken.sql")).migrations() }
        }
    }
})
