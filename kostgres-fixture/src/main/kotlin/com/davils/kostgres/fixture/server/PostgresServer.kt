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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kostgres.fixture.server

import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.Network
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.Transferable
import org.testcontainers.utility.DockerImageName
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

@Suppress("SpreadOperator")
public class PostgresServer(
    files: Map<String, String>,
    network: Network? = null,
    alias: String? = null,
    ready: String = READY,
    readyTimes: Int = STARTS,
    command: List<String> = emptyList(),
    environment: Map<String, String> = emptyMap(),
) {
    private val databases = AtomicInt(0)

    public val container: GenericContainer<*> = GenericContainer(DockerImageName.parse(IMAGE))

    public val host: String get() = container.host

    public val port: Int get() = container.getMappedPort(PORT)

    init {
        container.withExposedPorts(PORT)
        container.withEnv("POSTGRES_USER", ADMIN)
        container.withEnv("POSTGRES_PASSWORD", ADMIN_PASSWORD)
        container.withEnv("POSTGRES_INITDB_ARGS", INITDB_ARGUMENTS)
        environment.forEach { (name, value) -> container.withEnv(name, value) }
        container.waitingFor(Wait.forLogMessage(ready, readyTimes))
        files.forEach { (path, text) -> container.withCopyToContainer(fileOf(text), path) }
        network?.let { found -> container.withNetwork(found) }
        alias?.let { name -> container.withNetworkAliases(name) }
        if (command.isNotEmpty()) container.withCommand(*command.toTypedArray())
        container.start()
    }

    public fun createDatabase(owner: String = Roles.APPLICATION): String {
        val name = DATABASE_PREFIX + databases.incrementAndFetch()
        execute("create database $name owner $owner")
        return name
    }

    public fun dropDatabase(name: String) {
        execute("drop database if exists $name with (force)")
    }

    public fun execute(statement: String, database: String = MAINTENANCE_DATABASE): String {
        val result = container.execInContainer(
            "psql",
            "--username=$ADMIN",
            "--dbname=$database",
            "--set=ON_ERROR_STOP=1",
            "--no-align",
            "--tuples-only",
            "--command=$statement",
        )
        check(result.exitCode == 0) { "psql refused a statement: ${result.stderr}" }
        return result.stdout.trim()
    }

    private fun fileOf(text: String): Transferable = Transferable.of(text.encodeToByteArray(), READABLE)

    public fun stop() {
        container.stop()
    }

    public companion object {
        public const val PORT: Int = 5432
        public const val IMAGE: String =
            "postgres:18.6-trixie@sha256:e3d24f6906d0760bf4da0dae872415391ededefad23fd471c47dc53b0ddf3c42"
        public const val ADMIN: String = "kostgres_admin"
        public const val ADMIN_PASSWORD: String = "kostgres-admin-secret"
        public const val READY: String = ".*database system is ready to accept connections.*"
        public const val STARTS: Int = 2
        private const val MAINTENANCE_DATABASE: String = "postgres"
        private const val DATABASE_PREFIX: String = "kostgres_test_"
        private const val INITDB_ARGUMENTS: String =
            "--encoding=UTF8 --locale-provider=builtin --locale=C.UTF-8 --auth-local=trust --auth-host=scram-sha-256"
        private const val READABLE: Int = 0b110_100_100
    }
}
