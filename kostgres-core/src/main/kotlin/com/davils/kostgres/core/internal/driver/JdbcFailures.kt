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

import org.postgresql.util.PSQLException
import java.net.SocketTimeoutException
import java.sql.SQLException
import java.sql.SQLTimeoutException
import java.sql.SQLTransientConnectionException
import javax.net.ssl.SSLException

internal object JdbcFailures {
    private const val DEPTH: Int = 16
    private const val CONNECTION_CLASS: String = "08"

    fun of(exception: SQLException): DriverFailure {
        val chain = generateSequence<Throwable>(exception) { failure -> failure.cause }
        val causes = chain.take(DEPTH).toList()
        return refused(causes) ?: insecure(causes) ?: timedOut(causes) ?: answered(exception, causes)
    }

    fun ofBorrow(exception: SQLException): DriverFailure {
        if (exception !is SQLTransientConnectionException) return of(exception)
        val cause = exception.cause as? SQLException ?: return DriverFailure.TimedOut(exception.message)
        return of(cause)
    }

    private fun refused(causes: List<Throwable>): DriverFailure? {
        val refusal = causes.firstNotNullOfOrNull { cause -> cause as? HandshakeRefusal } ?: return null
        return DriverFailure.Refused(refusal.reason)
    }

    private fun insecure(causes: List<Throwable>): DriverFailure? {
        val refused = causes.firstOrNull { cause -> cause is SSLException } ?: return null
        return DriverFailure.Insecure(refused.message)
    }

    private fun timedOut(causes: List<Throwable>): DriverFailure? {
        val expired = causes.firstOrNull { cause -> cause is SocketTimeoutException || cause is SQLTimeoutException }
            ?: return null
        return DriverFailure.TimedOut(expired.message)
    }

    private fun answered(exception: SQLException, causes: List<Throwable>): DriverFailure {
        val state = exception.sqlState
        if (state == null || state.startsWith(CONNECTION_CLASS)) return DriverFailure.Broken(exception.message)
        val details = causes.firstNotNullOfOrNull { cause -> (cause as? PSQLException)?.serverErrorMessage }
        return DriverFailure.Answered(
            state = state,
            constraint = details?.constraint,
            table = details?.table,
            column = details?.column,
            reason = details?.message ?: exception.message,
        )
    }
}
