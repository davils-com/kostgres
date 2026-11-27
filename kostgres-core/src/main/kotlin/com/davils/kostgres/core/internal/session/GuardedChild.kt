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
import java.sql.CallableStatement
import java.sql.Connection
import java.sql.DatabaseMetaData
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Statement

internal class GuardedChild private constructor(
    private val target: Any?,
    private val own: Class<*>,
    private val guard: Connection,
) : InvocationHandler {
    override fun invoke(proxy: Any, method: Method, arguments: Array<out Any?>?): Any? {
        val given = arguments.orEmpty()
        if (isWrapping(method)) return wrapped(proxy = proxy, method = method, arguments = given, own = own)
        return answered(method = method, arguments = given)
    }

    @Suppress("SpreadOperator")
    private fun answered(method: Method, arguments: Array<out Any?>): Any? {
        if (method.name == GET_CONNECTION) return guard
        try {
            return guarded(value = method.invoke(target, *arguments), declared = method.returnType, guard = guard)
        } catch (thrown: InvocationTargetException) {
            throw thrown.targetException
        }
    }

    companion object {
        private const val UNWRAP: String = "unwrap"
        private const val IS_WRAPPER_FOR: String = "isWrapperFor"
        private const val GET_CONNECTION: String = "getConnection"

        private val GUARDED: List<Class<*>> = listOf(
            CallableStatement::class.java,
            PreparedStatement::class.java,
            Statement::class.java,
            DatabaseMetaData::class.java,
            ResultSet::class.java,
        )

        fun isWrapping(method: Method): Boolean = method.name == UNWRAP || method.name == IS_WRAPPER_FOR

        fun wrapped(proxy: Any, method: Method, arguments: Array<out Any?>, own: Class<*>): Any {
            val isOwn = (arguments.firstOrNull() as? Class<*>)?.isAssignableFrom(own) == true
            if (method.name == IS_WRAPPER_FOR) return isOwn
            check(isOwn) { "A module of Kostgres may not unwrap an object of the connection of a transaction" }
            return proxy
        }

        fun guarded(value: Any?, declared: Class<*>, guard: Connection): Any? {
            val own = GUARDED.firstOrNull { type -> type.isInstance(value) && declared.isAssignableFrom(type) }
            if (own == null) return value
            return proxyOf(value = value, own = own, guard = guard)
        }

        private fun proxyOf(value: Any?, own: Class<*>, guard: Connection): Any {
            val handler = GuardedChild(target = value, own = own, guard = guard)
            return Proxy.newProxyInstance(own.classLoader, arrayOf(own), handler)
        }
    }
}
