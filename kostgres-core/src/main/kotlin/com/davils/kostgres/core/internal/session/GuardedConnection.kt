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

package com.davils.kostgres.core.internal.session

import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.sql.Connection

internal class GuardedConnection private constructor(private val connection: Connection) : InvocationHandler {
    @Suppress("SpreadOperator")
    override fun invoke(proxy: Any, method: Method, arguments: Array<out Any?>?): Any? {
        val given = arguments.orEmpty()
        check(
            isAllowed(method, given),
        ) { "A module of Kostgres may not call ${method.name} on the connection of a transaction" }
        if (method.name == UNWRAP || method.name == IS_WRAPPER_FOR) return wrapped(proxy, method, given)
        try {
            return method.invoke(connection, *given)
        } catch (thrown: InvocationTargetException) {
            throw thrown.targetException
        }
    }

    private fun isAllowed(method: Method, arguments: Array<out Any?>): Boolean {
        val isSavepointRollback = method.name == ROLLBACK && arguments.size == 1
        return method.name !in FORBIDDEN || isSavepointRollback
    }

    private fun wrapped(proxy: Any, method: Method, arguments: Array<out Any?>): Any {
        val type = arguments.firstOrNull() as? Class<*>
        val isConnection = type == Connection::class.java
        if (method.name == IS_WRAPPER_FOR) return isConnection
        check(isConnection) { "A module of Kostgres may not unwrap the connection of a transaction" }
        return proxy
    }

    companion object {
        private const val ROLLBACK: String = "rollback"
        private const val UNWRAP: String = "unwrap"
        private const val IS_WRAPPER_FOR: String = "isWrapperFor"

        private val FORBIDDEN: Set<String> = setOf(
            "commit",
            ROLLBACK,
            "close",
            "abort",
            "setAutoCommit",
            "setTransactionIsolation",
            "setReadOnly",
            "setCatalog",
            "setSchema",
            "setNetworkTimeout",
            "setHoldability",
            "setClientInfo",
            "setTypeMap",
        )

        fun of(connection: Connection): Connection {
            val loader = Connection::class.java.classLoader
            val proxy = Proxy.newProxyInstance(loader, arrayOf(Connection::class.java), GuardedConnection(connection))
            return proxy as Connection
        }
    }
}
