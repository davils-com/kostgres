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

package com.davils.kostgres.core.name

/**
 * The name of an object, optionally inside a schema.
 *
 * @property schema the schema of the object, or `null` to find it through the search path.
 * @property name the name of the object.
 * @since 1.0.0
 */
public class QualifiedName(public val schema: Identifier?, public val name: Identifier) {
    /**
     * The name in its quoted form, with the schema in front when there is one, such as `"billing"."invoices"`.
     *
     * @since 1.0.0
     */
    public val quoted: String
        get() {
            val inside = schema ?: return name.quoted
            return "${inside.quoted}.${name.quoted}"
        }

    /**
     * Creates the name of an object found through the search path.
     *
     * @param name the name of the object.
     * @since 1.0.0
     */
    public constructor(name: Identifier) : this(schema = null, name = name)

    override fun equals(other: Any?): Boolean = other is QualifiedName && other.schema == schema && other.name == name

    override fun hashCode(): Int = schema.hashCode() * HASH_FACTOR + name.hashCode()

    override fun toString(): String {
        val inside = schema ?: return name.value
        return "${inside.value}.${name.value}"
    }

    private companion object {
        private const val HASH_FACTOR: Int = 31
    }
}
