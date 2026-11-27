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

package com.davils.kostgres.migration.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.text.SafeText
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.migration.Drift
import com.davils.kostgres.migration.DriftKind
import com.davils.kostgres.migration.Migrated
import com.davils.kostgres.migration.Migration
import com.davils.kostgres.migration.MigrationFailure
import com.davils.kostgres.migration.MigratorConfiguration
import com.davils.kostgres.migration.Plan
import com.davils.kostgres.migration.Step
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.FlywayException
import org.flywaydb.core.api.MigrationInfo
import org.flywaydb.core.api.output.ValidateOutput
import java.sql.SQLException
import kotlin.time.TimeSource

internal class FlywayEngine(
    private val database: Database,
    configuration: MigratorConfiguration,
    migrations: List<Migration>,
    credentials: Credentials,
    schema: Identifier?,
) {
    private val flyway: Flyway = flywayOf(
        configuration = configuration,
        migrations = migrations,
        credentials = credentials,
        schema = schema,
    )

    fun planned(): Outcome<Plan, MigrationFailure> = attempt {
        val drifts = flyway.validateWithResult().invalidMigrations.map(::driftOf)
        val info = flyway.info()
        Plan(pending = info.pending().map(::stepOf), drifts = drifts, version = currentVersion())
    }

    fun migrated(timeSource: TimeSource): Outcome<Migrated, MigrationFailure> {
        val validated = attempt { flyway.validateWithResult().invalidMigrations.map(::driftOf) }
        return validated.flatMap { drifts ->
            Outcome.Failure(MigrationFailure.Drifted(drifts)).takeIf { drifts.isNotEmpty() } ?: applied(timeSource)
        }
    }

    private fun applied(timeSource: TimeSource): Outcome<Migrated, MigrationFailure> = attempt {
        val started = timeSource.markNow()
        val outputs = flyway.migrate().migrations
        val applied = outputs.map { output -> Step(version = output.version, description = output.description) }
        Migrated(applied = applied, version = currentVersion(), duration = started.elapsedNow())
    }

    private fun flywayOf(
        configuration: MigratorConfiguration,
        migrations: List<Migration>,
        credentials: Credentials,
        schema: Identifier?,
    ): Flyway {
        val fluent = Flyway.configure(FlywayEngine::class.java.classLoader)
        fluent.loggers(SilentLogCreator::class.java.name)
        fluent.dataSource(SessionDataSource(database, credentials))
        fluent.resourceProvider(SourceResources(migrations))
        fluent.javaMigrationClassProvider(NoMigrationClasses())
        fluent.table(configuration.table.value)
        schema?.let { name -> fluent.defaultSchema(name.value).schemas(name.value) }
        fluent.createSchemas(configuration.isSchemaCreated)
        fluent.initSql(initSqlOf(configuration))
        fluent.cleanDisabled(true)
        fluent.outOfOrder(false)
        fluent.validateOnMigrate(true)
        fluent.validateMigrationNaming(true)
        fluent.baselineOnMigrate(false)
        fluent.group(false)
        fluent.mixed(false)
        fluent.connectRetries(0)
        fluent.skipDefaultCallbacks(true)
        fluent.failOnMissingLocations(false)
        fluent.placeholderReplacement(false)
        fluent.ignoreMigrationPatterns(PENDING)
        return fluent.load()
    }

    private fun initSqlOf(configuration: MigratorConfiguration): String =
        "set statement_timeout = ${configuration.statementTimeout.inWholeMilliseconds}; " +
            "set lock_timeout = ${configuration.lockTimeout.inWholeMilliseconds}"

    private fun currentVersion(): String? {
        val current = flyway.info().current() ?: return null
        return current.version.version
    }

    private fun stepOf(info: MigrationInfo): Step {
        val version = info.version.version
        return Step(version = version, description = info.description)
    }

    private fun driftOf(invalid: ValidateOutput): Drift {
        val code = invalid.errorDetails.errorCode.toString()
        return Drift(version = invalid.version, description = invalid.description, kind = kindOf(code))
    }

    private fun kindOf(code: String): DriftKind = KINDS[code] ?: DriftKind.Other

    private inline fun <T> attempt(action: () -> T): Outcome<T, MigrationFailure> = try {
        Outcome.Success(action())
    } catch (refused: FlywayException) {
        Outcome.Failure(failureOf(refused))
    }

    private fun failureOf(refused: FlywayException): MigrationFailure {
        val causes = generateSequence<Throwable>(refused) { failure -> failure.cause }
        val database = causes.take(DEPTH).firstNotNullOfOrNull { cause -> cause as? SQLException }
            ?: return MigrationFailure.Engine(SafeText.text(refused.message.orEmpty()))
        return MigrationFailure.Database(this.database.sessions.failureOf(database, Phase.Execute))
    }

    private companion object {
        private const val DEPTH: Int = 16
        private const val PENDING: String = "*:pending"

        private val KINDS: Map<String, DriftKind> = mapOf(
            "CHECKSUM_MISMATCH" to DriftKind.Checksum,
            "DESCRIPTION_MISMATCH" to DriftKind.Description,
            "TYPE_MISMATCH" to DriftKind.Type,
            "APPLIED_VERSIONED_MIGRATION_NOT_RESOLVED" to DriftKind.Missing,
            "APPLIED_REPEATABLE_MIGRATION_NOT_RESOLVED" to DriftKind.Missing,
            "FAILED_VERSIONED_MIGRATION" to DriftKind.Failed,
            "FAILED_REPEATABLE_MIGRATION" to DriftKind.Failed,
        )
    }
}
