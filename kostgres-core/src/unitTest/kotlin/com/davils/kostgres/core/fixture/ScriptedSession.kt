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

import com.davils.kostgres.core.internal.driver.DriverFailure
import com.davils.kostgres.core.internal.driver.DriverOutcome
import com.davils.kostgres.core.internal.session.SessionApi
import com.davils.kostgres.core.internal.session.SessionBegin
import java.sql.Connection
import java.sql.SQLException
import java.util.concurrent.CopyOnWriteArrayList

internal class ScriptedSession(
    private val connection: Connection = fakeConnection(),
    var begin: DriverOutcome<Unit> = DONE,
    var commit: DriverOutcome<Unit> = DONE,
    var rollback: DriverOutcome<Unit> = DONE,
    var settings: DriverOutcome<Unit> = DONE,
) : SessionApi {
    val calls: MutableList<String> = CopyOnWriteArrayList()

    override fun begin(begin: SessionBegin): DriverOutcome<Unit> = recorded(name = "begin", outcome = this.begin)

    override fun settings(settings: Map<String, String>): DriverOutcome<Unit> =
        recorded(name = "settings", outcome = this.settings)

    override fun <T> run(block: (Connection) -> T): DriverOutcome<T> {
        calls += "run"
        return try {
            DriverOutcome.Done(block(connection))
        } catch (refused: SQLException) {
            DriverOutcome.Failed(DriverFailure.Answered(state = refused.sqlState ?: UNKNOWN_STATE))
        }
    }

    override fun commit(): DriverOutcome<Unit> = recorded(name = "commit", outcome = commit)

    override fun rollback(): DriverOutcome<Unit> = recorded(name = "rollback", outcome = rollback)

    override fun cancel() {
        calls += "cancel"
    }

    override fun abort() {
        calls += "abort"
    }

    override fun discard() {
        calls += "discard"
    }

    override fun close() {
        calls += "close"
    }

    private fun recorded(name: String, outcome: DriverOutcome<Unit>): DriverOutcome<Unit> {
        calls += name
        return outcome
    }

    companion object {
        val DONE: DriverOutcome<Unit> = DriverOutcome.Done(Unit)
        private const val UNKNOWN_STATE: String = "XX000"

        fun failed(failure: DriverFailure): DriverOutcome<Unit> = DriverOutcome.Failed(failure)
    }
}
