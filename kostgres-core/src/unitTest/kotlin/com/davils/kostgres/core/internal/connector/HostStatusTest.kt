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

package com.davils.kostgres.core.internal.connector

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.postgresql.util.HostSpec
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private val first: HostSpec = HostSpec("db-1", 5432)
private val second: HostSpec = HostSpec("db-2", 5432)
private val hosts: List<HostSpec> = listOf(first, second)

class HostStatusTest : FunSpec({
    context("the order of the hosts") {
        test("keeps the order of the endpoint while every host answered") {
            val status = HostStatus(recheck = 10.seconds, timeSource = TestTimeSource())

            status.ordered(hosts) shouldBe hosts
        }

        test("tries a host that failed last until the recheck has passed") {
            val clock = TestTimeSource()
            val status = HostStatus(recheck = 10.seconds, timeSource = clock)
            status.failed(first)

            status.ordered(hosts) shouldBe listOf(second, first)
            clock += 10.seconds
            status.ordered(hosts) shouldBe hosts
        }

        test("forgets a failure once the host answered again") {
            val status = HostStatus(recheck = 10.seconds, timeSource = TestTimeSource())
            status.failed(first)
            status.succeeded(first)

            status.ordered(hosts) shouldBe hosts
        }

        test("still tries every host when all of them failed") {
            val status = HostStatus(recheck = 10.seconds, timeSource = TestTimeSource())
            status.failed(first)
            status.failed(second)

            status.ordered(hosts) shouldBe hosts
        }
    }
})
