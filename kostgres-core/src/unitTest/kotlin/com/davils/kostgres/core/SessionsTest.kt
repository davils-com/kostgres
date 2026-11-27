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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.fixture.CrashingConnector
import com.davils.kostgres.core.fixture.OpeningConnector
import com.davils.kostgres.core.fixture.USER
import com.davils.kostgres.core.fixture.failedAs
import com.davils.kostgres.core.fixture.scripted
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.sql.Connection
import java.sql.SQLException

class SessionsTest : FunSpec({
    context("the sessions outside the pools") {
        test("open a dedicated connection and refuse one once closed") {
            scripted(this, connector = OpeningConnector) { database ->
                val sessions = database.sessions
                sessions.dedicated().shouldBeInstanceOf<Outcome.Success<Connection>>()
                sessions.connectNow(sessions.currentCredentials()).isClosed shouldBe false
                sessions.currentCredentials().user shouldBe USER
                sessions.toString() shouldBe "Sessions"
                database.close()
                sessions.dedicated() shouldBe Outcome.Failure(DatabaseFailure.Closed)
                shouldThrow<SQLException> { sessions.connectNow(Credentials.Certificate(USER)) }
            }
        }

        test("classify a connector that fails and pass on one that crashes") {
            scripted(this) { database ->
                database.sessions.dedicated().failedAs<DatabaseFailure.Connection>()
            }
            scripted(this, connector = CrashingConnector) { database ->
                shouldThrow<IllegalStateException> { database.sessions.dedicated() }
            }
        }
    }
})
