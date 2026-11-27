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

package com.davils.kostgres.core.internal.driver

import com.davils.kostgres.core.failure.UnsupportedReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.net.SocketTimeoutException
import java.sql.SQLException
import java.sql.SQLTimeoutException
import java.sql.SQLTransientConnectionException
import javax.net.ssl.SSLHandshakeException

private const val UNIQUE: String = "23505"

class JdbcFailuresTest : FunSpec({
    context("a failure of the driver") {
        test("is a refusal of the handshake wherever it sits in the chain of causes") {
            val wrapped = SQLException("outer", "08001", HandshakeRefusal(UnsupportedReason.ServerVersion))

            JdbcFailures.of(wrapped) shouldBe DriverFailure.Refused(UnsupportedReason.ServerVersion)
        }

        test("is insecure when TLS failed, timed out when a socket or statement timed out") {
            JdbcFailures
                .of(SQLException("tls", "08006", SSLHandshakeException("bad")))
                .shouldBeInstanceOf<DriverFailure.Insecure>()
            JdbcFailures
                .of(SQLException("slow", "08006", SocketTimeoutException("read")))
                .shouldBeInstanceOf<DriverFailure.TimedOut>()
            JdbcFailures.of(SQLTimeoutException("slow")).shouldBeInstanceOf<DriverFailure.TimedOut>()
        }

        test("is broken without a state or with a state of a connection, and answered otherwise") {
            JdbcFailures.of(SQLException("gone")).shouldBeInstanceOf<DriverFailure.Broken>()
            JdbcFailures.of(SQLException("gone", "08003")).shouldBeInstanceOf<DriverFailure.Broken>()
            val answered = JdbcFailures.of(SQLException("duplicate", UNIQUE))
            answered.shouldBeInstanceOf<DriverFailure.Answered>().state shouldBe UNIQUE
        }
    }

    context("a failure of a borrow") {
        test("hands on the cause HikariCP kept, or times out without one") {
            val kept = SQLTransientConnectionException("timeout", "08001", SQLException("refused", "28P01"))

            JdbcFailures.ofBorrow(kept).shouldBeInstanceOf<DriverFailure.Answered>().state shouldBe "28P01"
            JdbcFailures
                .ofBorrow(SQLTransientConnectionException("timeout"))
                .shouldBeInstanceOf<DriverFailure.TimedOut>()
            JdbcFailures.ofBorrow(SQLException("other", UNIQUE)).shouldBeInstanceOf<DriverFailure.Answered>()
        }
    }
})
