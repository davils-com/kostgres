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

import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

private val DEFAULTS: Map<Class<*>?, Any> =
    listOf(false, 0, 0L, 0.0).associateBy { value -> value::class.javaPrimitiveType }

internal fun <T> proxyOf(type: Class<T>, handlers: Map<String, FakeHandler>): T {
    val named: FakeHandler = { _ -> "Fake${type.simpleName}" }
    val all = handlers + ("toString" to named)
    val handler = InvocationHandler { _, method, arguments ->
        val fallback: FakeHandler = { _ -> DEFAULTS[method.returnType] }
        val handle = all[method.name] ?: fallback
        handle(arguments?.toList().orEmpty())
    }
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type), handler))
}
