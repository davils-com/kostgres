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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.migration

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kore.core.text.SafeText
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.migration.internal.FlywayEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * Brings the schema of a database to the migrations of its source with Flyway, built by [migrator].
 *
 * Every run reads the migrations from the source, opens a connection of its own through the sealed driver path of
 * the database, with the timeouts of the migrator set on it, and lets Flyway take its advisory lock, so concurrent
 * migrators of the same schema run one after the other. Flyway reads no file, scans nothing, cleans nothing, applies
 * nothing out of order and logs nothing. A migrator is also a health indicator: it reports the last plan or run
 * without reaching the server, down after drift or a failure, degraded while migrations are pending.
 *
 * @property configuration the description of the migrator.
 * @since 1.0.0
 */
public class Migrator internal constructor(
    private val database: Database,
    private val source: MigrationSource,
    public val configuration: MigratorConfiguration,
) : HealthIndicator {
    private val last = MutableStateFlow<Outcome<Plan, MigrationFailure>?>(null)
    private val timeSource = database.configuration.telemetry.timeSource

    /**
     * Applies every pending migration, after checking that nothing drifted.
     *
     * @return what it applied; `Drifted` without applying anything when an applied migration differs from the
     *   source; or why it failed.
     * @since 1.0.0
     */
    public suspend fun migrate(): Outcome<Migrated, MigrationFailure> {
        val migrated = engineOf(configuration.schema) { engine -> engine.migrated(timeSource) }
        last.value = migrated.map { done -> Plan(pending = emptyList(), drifts = emptyList(), version = done.version) }
        return migrated
    }

    /**
     * Plans a run without applying anything: what is pending, what drifted and where the schema stands.
     *
     * @return the plan, or why it could not be made.
     * @since 1.0.0
     */
    public suspend fun plan(): Outcome<Plan, MigrationFailure> {
        val planned = engineOf(configuration.schema) { engine -> engine.planned() }
        last.value = planned
        return planned
    }

    /**
     * Checks that the applied migrations match the source; pending migrations are no failure.
     *
     * @return the version of the schema; `Drifted` when an applied migration differs from the source.
     * @since 1.0.0
     */
    public suspend fun validate(): Outcome<String?, MigrationFailure> = when (val planned = plan()) {
        is Outcome.Success -> validated(planned.value)
        is Outcome.Failure -> planned
    }

    /**
     * The version of the schema.
     *
     * @return the version, `null` before the first migration, or why it could not be read.
     * @since 1.0.0
     */
    public suspend fun version(): Outcome<String?, MigrationFailure> = plan().map { planned -> planned.version }

    /**
     * Migrates the schema of every tenant of tenancy by schemas, `tenant_<tenant>` by default, one after the other,
     * and stops at the first that fails.
     *
     * @param tenants the tenants.
     * @return what was applied per tenant, or why a tenant failed.
     * @throws IllegalArgumentException if a tenant does not name a valid schema.
     * @since 1.0.0
     */
    public suspend fun migrateTenants(tenants: List<String>): Outcome<Map<String, Migrated>, MigrationFailure> {
        val prefix = database.configuration.tenancy.schemaPrefix
        val migrated = linkedMapOf<String, Migrated>()
        for (tenant in tenants) {
            val schema = Identifier(prefix + tenant)
            val outcome = engineOf(schema) { engine -> engine.migrated(timeSource) }
            if (outcome is Outcome.Failure) return outcome
            migrated[tenant] = (outcome as Outcome.Success).value
        }
        return Outcome.Success(migrated)
    }

    override suspend fun check(): Health = when (val known = last.value) {
        null -> Health.Up
        is Outcome.Failure -> Health.down(ReasonCode.CheckFailed)
        is Outcome.Success -> healthOf(known.value)
    }

    override fun toString(): String = "Migrator($configuration)"

    private fun healthOf(plan: Plan): Health {
        if (plan.drifts.isNotEmpty()) return Health.down(ReasonCode.StateMatched)
        return Health.degraded(ReasonCode.StateMatched).takeIf { plan.pending.isNotEmpty() } ?: Health.Up
    }

    private fun validated(plan: Plan): Outcome<String?, MigrationFailure> {
        if (plan.drifts.isNotEmpty()) return Outcome.Failure(MigrationFailure.Drifted(plan.drifts))
        return Outcome.Success(plan.version)
    }

    private suspend fun <T> engineOf(
        schema: Identifier?,
        action: (FlywayEngine) -> Outcome<T, MigrationFailure>,
    ): Outcome<T, MigrationFailure> {
        val listed = when (val sourced = sourced()) {
            is Outcome.Success -> sourced.value
            is Outcome.Failure -> return sourced
        }
        val credentials = configuration.owner ?: database.sessions.currentCredentials()
        val engine = FlywayEngine(
            database = database,
            configuration = configuration,
            migrations = listed,
            credentials = credentials,
            schema = schema,
        )
        return withContext(database.dispatcher) { action(engine) }
    }

    private suspend fun sourced(): Outcome<List<Migration>, MigrationFailure> {
        val migrations = attempted { source.migrations() }
        return migrations.fold(onSuccess = ::unique, onFailure = ::unread)
    }

    private fun unique(listed: List<Migration>): Outcome<List<Migration>, MigrationFailure> {
        val versions = listed.map { migration -> migration.version }
        val isUnique = versions.distinct().size == versions.size
        return Outcome.Success(listed).takeIf { isUnique } ?: Outcome.Failure(MigrationFailure.Source(TWICE))
    }

    private fun unread(failure: Throwable): Outcome<List<Migration>, MigrationFailure> =
        Outcome.Failure(MigrationFailure.Source(SafeText.text(failure.message.orEmpty())))

    private companion object {
        private const val TWICE: String = "Two migrations of the source share a version"
    }
}
