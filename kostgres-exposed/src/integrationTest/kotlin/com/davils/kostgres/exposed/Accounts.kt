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

package com.davils.kostgres.exposed

import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.exposed.column.cidr
import com.davils.kostgres.exposed.column.citext
import com.davils.kostgres.exposed.column.inet
import com.davils.kostgres.exposed.column.inetInterface
import com.davils.kostgres.exposed.column.instant
import com.davils.kostgres.exposed.column.ltree
import com.davils.kostgres.exposed.column.tsvector
import com.davils.kostgres.exposed.table.KostgresTable

internal object Accounts : KostgresTable(Identifier("accounts")) {
    val email = citext("email").uniqueIndex()
    val address = inet("address").nullable()
    val gateway = inetInterface("gateway").nullable()
    val network = cidr("network").nullable()
    val path = ltree("path").nullable()
    val document = tsvector("document").nullable()
    val seenAt = instant("seen_at").nullable()
}
