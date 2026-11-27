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

package com.davils.kostgres.fixture.server

public object Roles {
    public const val APPLICATION: String = "kostgres_app"
    public const val PASSWORD: String = "kostgres-app-secret"
    public const val CERTIFIED: String = "kostgrescert"
    public const val PRIVILEGED: String = "kostgres_bypass"
    public const val OWNER: String = "kostgres_owner"
    public const val REPLICATOR: String = "kostgres_replicator"

    internal val script: String = lines(
        "create role $APPLICATION login password '$PASSWORD' nosuperuser nocreatedb nocreaterole noreplication;",
        "create role $CERTIFIED login nosuperuser nocreatedb nocreaterole noreplication;",
        "create role $PRIVILEGED login password '$PASSWORD' nosuperuser bypassrls;",
        "create role $OWNER login password '$PASSWORD' nosuperuser nocreatedb nocreaterole;",
        "create role $REPLICATOR login replication password '$PASSWORD';",
    )

    internal fun lines(vararg lines: String): String = lines.joinToString(separator = "\n", postfix = "\n")
}
