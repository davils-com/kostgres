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

package com.davils.kostgres.migration.internal

import com.davils.kostgres.migration.Migration
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

private val first: Migration =
    Migration(version = "1", description = "create items", script = "create table items (id bigint)")
private val second: Migration =
    Migration(version = "2", description = "add name", script = "alter table items add column name text")

class SourceResourcesTest : FunSpec({
    context("the resources of a source") {
        test("name every migration as Flyway expects and hand out its script") {
            val resource = MigrationResource(first)

            resource.filename shouldBe "V1__create_items.sql"
            resource.relativePath shouldBe "V1__create_items.sql"
            resource.absolutePath shouldBe "kostgres:V1__create_items.sql"
            resource.absolutePathOnDisk shouldBe "kostgres:V1__create_items.sql"
            resource.read().use { reader -> reader.readText() } shouldBe first.script
        }

        test("are found by name and by prefix and suffix, and nothing else") {
            val resources = SourceResources(listOf(first, second))

            resources.getResource("V2__add_name.sql")?.filename shouldBe "V2__add_name.sql"
            resources.getResource("V9__missing.sql") shouldBe null
            resources.getResources("V", arrayOf(".sql")).size shouldBe 2
            resources.getResources("R", arrayOf(".sql")).shouldBeEmpty()
            resources.getResources("V", arrayOf(".java")).shouldBeEmpty()
        }
    }

    context("the parts Flyway never needs") {
        test("are empty and silent") {
            NoMigrationClasses().classes.shouldBeEmpty()
            val log = SilentLogCreator().createLogger(SourceResourcesTest::class.java)
            log.debug("debug")
            log.info("info")
            log.warn("warn")
            log.error("error")
            log.error("error", IllegalStateException("boom"))
            log.notice("notice")
        }
    }
})
