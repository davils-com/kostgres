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

package com.davils.kostgres.exposed.column

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.konnect.internetprotocol.network.IpInterface
import com.davils.konnect.internetprotocol.network.IpNetwork
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestampWithTimeZone
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant

private const val INET: String = "inet"
private const val CIDR: String = "cidr"
private const val CITEXT: String = "citext"
private const val LTREE: String = "ltree"
private const val TSVECTOR: String = "tsvector"
private const val PREFIX_SEPARATOR: Char = '/'

/**
 * A `timestamp with time zone` column read and written as an [Instant], stored in UTC.
 *
 * @receiver the table.
 * @param name the name of the column.
 * @return the column.
 * @since 1.0.0
 */
public fun Table.instant(name: String): Column<Instant> = timestampWithTimeZone(name).transform(
    wrap = { stored -> stored.toInstant().toKotlinInstant() },
    unwrap = { instant -> instant.toJavaInstant().atOffset(ZoneOffset.UTC) },
)

/**
 * An `inet` column that holds a single address, read and written as an [IpAddress]. A value with a prefix shorter
 * than its address, which is an interface, fails to read; such values belong in [inetInterface].
 *
 * @receiver the table.
 * @param name the name of the column.
 * @return the column.
 * @since 1.0.0
 */
public fun Table.inet(name: String): Column<IpAddress> =
    registerColumn(name, TypedTextColumnType(type = INET, read = IpAddress::parse, written = IpAddress::toString))

/**
 * An `inet` column that holds an address with the prefix of its network, read and written as an [IpInterface]. The
 * server prints an address whose prefix covers all its bits without the prefix; it reads back with that prefix.
 *
 * @receiver the table.
 * @param name the name of the column.
 * @return the column.
 * @since 1.0.0
 */
public fun Table.inetInterface(name: String): Column<IpInterface> = registerColumn(
    name,
    TypedTextColumnType(type = INET, read = ::interfaceOf, written = IpInterface::toString),
)

/**
 * A `cidr` column, read and written as an [IpNetwork].
 *
 * @receiver the table.
 * @param name the name of the column.
 * @return the column.
 * @since 1.0.0
 */
public fun Table.cidr(name: String): Column<IpNetwork> =
    registerColumn(name, TypedTextColumnType(type = CIDR, read = IpNetwork::parse, written = IpNetwork::toString))

/**
 * A `citext` column, text compared without regard to case; the extension `citext` must exist.
 *
 * @receiver the table.
 * @param name the name of the column.
 * @return the column.
 * @since 1.0.0
 */
public fun Table.citext(name: String): Column<String> = text(name, type = CITEXT)

/**
 * An `ltree` column, a label path such as `top.science.astronomy`; the extension `ltree` must exist.
 *
 * @receiver the table.
 * @param name the name of the column.
 * @return the column.
 * @since 1.0.0
 */
public fun Table.ltree(name: String): Column<String> = text(name, type = LTREE)

/**
 * A `tsvector` column, a document prepared for full text search, read and written in its text form.
 *
 * @receiver the table.
 * @param name the name of the column.
 * @return the column.
 * @since 1.0.0
 */
public fun Table.tsvector(name: String): Column<String> = text(name, type = TSVECTOR)

private fun Table.text(name: String, type: String): Column<String> =
    registerColumn(name, TypedTextColumnType(type = type, read = { text -> text }, written = { text -> text }))

private fun interfaceOf(text: String): IpInterface {
    if (PREFIX_SEPARATOR in text) return IpInterface.parse(text)
    val address = IpAddress.parse(text)
    return IpInterface.parse("$address$PREFIX_SEPARATOR${address.version.bitLength}")
}
