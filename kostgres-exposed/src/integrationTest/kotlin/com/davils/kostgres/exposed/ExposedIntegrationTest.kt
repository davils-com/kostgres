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

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.konnect.internetprotocol.network.IpInterface
import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.identity.UuidVersion
import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.exposed.paging.DEFAULT_PAGE_SIZE
import com.davils.kostgres.exposed.paging.Keyset
import com.davils.kostgres.exposed.paging.Page
import com.davils.kostgres.exposed.paging.page
import com.davils.kostgres.fixture.database.TestDatabases
import com.davils.kostgres.fixture.server.Roles
import com.davils.kostgres.fixture.server.Servers
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import com.davils.kore.core.identity.Uuid as KoreUuid

private const val EVENTS: Int = 2_500
private val SETTLED: Duration = 10.seconds
private val SLOW_COLLECTOR: Duration = 200.milliseconds
private const val RANKS: Int = 7
private const val SMALL_PAGE: Int = 3
private const val LARGE_PAGE: Int = 1_000
private const val EARLY: Int = 5
private const val FETCH_SIZE: Int = 100
private const val ADA: String = "ada@example.org"
private const val EXTENSIONS: String = "create extension citext; create extension ltree"
private const val DOCUMENT: String = "'astronomy':1 'science':2"
private val SEEN: Instant = Instant.parse("2026-11-27T10:15:30.123456Z")
private val CREATED: Instant = Instant.parse("2026-01-01T00:00:00Z")
private val HOST: IpAddress = IpAddress.parse("2001:db8::1")
private val GATEWAY: IpInterface = IpInterface.parse("192.0.2.1/24")
private val NETWORK: IpNetwork = IpNetwork.parse("10.0.0.0/8")

private fun <T> Outcome<T, DatabaseFailure>.value(): T = shouldBeInstanceOf<Outcome.Success<T>>().value

private suspend fun ExposedDatabase.ids(): List<Uuid> = read {
    val ids = Events.selectAll().map { row -> row[Events.id] }
    ids.sorted()
}.value()

private suspend fun ExposedDatabase.idPage(after: Uuid?, order: SortOrder): Page<Uuid, Uuid> = read {
    Events.selectAll().page(key = Events.id, after = after, size = SMALL_PAGE, order = order) { row -> row[Events.id] }
}.value()

private suspend fun ExposedDatabase.ranks(): List<Int> {
    val ranks = mutableListOf<Int>()
    var after: Keyset<Int, Uuid>? = null
    do {
        val page = read {
            Events.selectAll().page(
                first = Events.rank,
                second = Events.id,
                after = after,
                size = LARGE_PAGE,
                order = SortOrder.DESC,
            ) { row -> row[Events.rank] }
        }.value()
        ranks += page.items
        after = page.next
    } while (after != null)
    return ranks
}

private suspend fun Database.accounts(): Long {
    val counted = statement("select count(*) as n from accounts") {}
    return read { single(counted) { row -> row["n", SqlType.Int8] }.bind() }.value() ?: 0L
}

class ExposedIntegrationTest : FunSpec({
    val server = Servers.secured

    test("writes and reads typed columns in a transaction of Kostgres and keeps updatedAt current") {
        val name = server.createDatabase()
        server.execute(EXTENSIONS, database = name)
        val database = TestDatabases.secured(this, server, name)
        val exposed = database.exposed()
        try {
            exposed.transaction {
                SchemaUtils.create(Accounts)
                Accounts.updatedAtTrigger().forEach { sql -> exec(sql) }
            } shouldBe Outcome.Success(Unit)
            val inserted = exposed.transaction {
                Accounts.insert { row ->
                    row[email] = "Ada@Example.org"
                    row[address] = HOST
                    row[gateway] = GATEWAY
                    row[network] = NETWORK
                    row[path] = "top.science.astronomy"
                    row[document] = DOCUMENT
                    row[seenAt] = SEEN
                    row[createdAt] = CREATED
                } get Accounts.id
            }
            val id = inserted.value()
            KoreUuid.parse(id.toString()).version shouldBe UuidVersion.TimeOrdered

            val found = exposed.read {
                val query = Accounts.selectAll().where { Accounts.email eq ADA }
                query.single()
            }
            val row: ResultRow = found.value()
            row[Accounts.address] shouldBe HOST
            row[Accounts.gateway] shouldBe GATEWAY
            row[Accounts.network] shouldBe NETWORK
            row[Accounts.path] shouldBe "top.science.astronomy"
            row[Accounts.document] shouldBe DOCUMENT
            row[Accounts.seenAt] shouldBe SEEN
            row[Accounts.createdAt] shouldBe CREATED
            exposed.transaction { Accounts.update { update -> update[gateway] = IpInterface.parse("192.0.2.9/32") } }
            val changed = exposed.read { Accounts.selectAll().single() }.value()
            changed[Accounts.gateway] shouldBe IpInterface.parse("192.0.2.9/32")
            changed[Accounts.updatedAt] shouldBeGreaterThan changed[Accounts.createdAt]
        } finally {
            exposed.close()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("commits and rolls back with the statements of Kostgres and classifies a failure") {
        val name = server.createDatabase()
        server.execute(EXTENSIONS, database = name)
        val database = TestDatabases.secured(this, server, name)
        val exposed = database.exposed()
        try {
            exposed.transaction { SchemaUtils.create(Accounts) }
            shouldThrow<IllegalStateException> {
                database.transaction {
                    val ran = exposed.run(this) {
                        Accounts.insert { row -> row[email] = ADA }
                        TransactionManager.current().commit()
                    }
                    ran.bind()
                    execute(statement("insert into accounts (id, email) values (uuidv7(), 'bob@example.org')")).bind()
                    error("roll back")
                }
            }
            database.accounts() shouldBe 0L

            exposed.transaction { Accounts.insert { row -> row[email] = ADA } }
            val duplicate = exposed.transaction { Accounts.insert { row -> row[email] = "ADA@example.org" } }
            val failure = duplicate.shouldBeInstanceOf<Outcome.Failure<DatabaseFailure>>().failure
            failure.shouldBeInstanceOf<DatabaseFailure.Server>().condition shouldBe Condition.UniqueViolation
        } finally {
            exposed.close()
            database.close()
            server.dropDatabase(name)
        }
    }

    test("pages by one key and by two, and streams rows to a collector that may stop early") {
        val name = server.createDatabase()
        server.execute("create schema audit authorization ${Roles.APPLICATION}", database = name)
        val database = TestDatabases.secured(this, server, name)
        val exposed = database.exposed { fetchSize = FETCH_SIZE }
        try {
            exposed.transaction {
                SchemaUtils.create(Events)
                Events.batchInsert(1..EVENTS) { index -> this[Events.rank] = index % RANKS }
            }
            val ids = exposed.ids()
            val first = exposed.idPage(after = null, order = SortOrder.ASC)
            first.items shouldContainExactly ids.take(SMALL_PAGE)
            exposed.idPage(after = first.next, order = SortOrder.ASC).items shouldContainExactly
                ids.drop(SMALL_PAGE).take(SMALL_PAGE)
            exposed.idPage(after = null, order = SortOrder.DESC).items shouldContainExactly
                ids.takeLast(SMALL_PAGE).reversed()
            exposed.idPage(after = ids[SMALL_PAGE - 1], order = SortOrder.DESC).let { last ->
                last.items shouldContainExactly ids.take(SMALL_PAGE - 1).reversed()
                last.next.shouldBeNull()
            }
            exposed.idPage(after = ids.last(), order = SortOrder.ASC).items shouldBe emptyList()
            val defaults = exposed.read {
                val byId = Events.selectAll().page(key = Events.id) { row -> row[Events.id] }
                val byRank = Events.selectAll().page(first = Events.rank, second = Events.id) { row -> row[Events.id] }
                val beyond = Keyset(first = RANKS, second = ids.last())
                val none = Events.selectAll().page(first = Events.rank, second = Events.id, after = beyond) { it }
                listOf(byId.items.size, byRank.items.size, none.items.size)
            }
            defaults shouldBe Outcome.Success(listOf(DEFAULT_PAGE_SIZE, DEFAULT_PAGE_SIZE, 0))
            val ranks = exposed.ranks()
            ranks shouldHaveSize EVENTS
            ranks shouldBe ranks.sortedDescending()

            val streamed = exposed.stream(rows = { Events.selectAll().asSequence() }) { rows -> rows.count() }
            streamed shouldBe Outcome.Success(EVENTS)
            val early = exposed.stream(rows = { Events.selectAll().asSequence() }) { rows -> rows.take(EARLY).toList() }
            early.value() shouldHaveSize EARLY
            shouldThrow<IllegalStateException> {
                withTimeout(SETTLED) {
                    val all: JdbcTransaction.() -> Sequence<ResultRow> = {
                        Events.selectAll().asSequence()
                    }
                    exposed.stream(rows = all) { rows -> rows.collect { error("stop") } }
                }
            }
            shouldThrow<TimeoutCancellationException> {
                withTimeout(SLOW_COLLECTOR) {
                    val all: JdbcTransaction.() -> Sequence<ResultRow> = {
                        Events.selectAll().asSequence()
                    }
                    exposed.stream(rows = all) { rows -> rows.collect { delay(SETTLED) } }
                }
            }
            exposed.read { Events.selectAll().count() } shouldBe Outcome.Success(EVENTS.toLong())
        } finally {
            exposed.close()
            database.close()
            server.dropDatabase(name)
        }
    }
})
