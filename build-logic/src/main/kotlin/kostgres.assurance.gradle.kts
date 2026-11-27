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

@file:Suppress("UnstableApiUsage")

import com.davils.kreate.assurance.ReportFormat
import com.davils.kreate.assurance.Severity
import java.time.Duration

plugins {
    id("kostgres.base")
}

val isRoot: Boolean = path == ":"

kreate {
    assurance {
        enabled = true
        runOnCheck = true
        reportOnly = false
        failOn = Severity.UNKNOWN
        minSeverity = Severity.UNKNOWN
        forbidIgnoreOf = setOf(Severity.CRITICAL)
        internalGroups = setOf("com.davils")
        maxAdvisoryAge = Duration.ofDays(1)
        reuseVerdictFor = Duration.ofHours(1)

        ignore("LOW_SCORECARD") {
            reason = "JetBrains' nullability annotations, which kotlinx-coroutines brings along, carry no runtime code."
            module = "org.jetbrains:annotations"
            expires = "2027-05-16"
        }

        ignore("LOW_SCORECARD") {
            reason = "Annotations of the Checker Framework that the PostgreSQL JDBC driver brings along; they carry " +
                "no runtime code."
            module = "org.checkerframework:checker-qual"
            expires = "2027-05-27"
        }

        ignore("RISK_SCORE") {
            reason = "Approved by the maintainer on 2026-11-27. The score of Flyway comes from its runner of " +
                "external scripts, its class definition for Java migrations, the deserialization of its license " +
                "check and addresses in its readme. kostgres-migration feeds Flyway only SQL resources of a " +
                "MigrationSource through its own ResourceProvider, gives it no Java migration classes, skips its " +
                "default callbacks and placeholders, and never loads a configuration file, so none of these paths " +
                "runs."
            module = "org.flywaydb:flyway-core"
            expires = "2027-05-27"
        }

        baseline {
            maxSeverity = Severity.LOW
            failOnStale = true
        }

        advisories {
            enabled = true
        }

        inspection {
            enabled = true
            failOnRisk = true
        }

        trust {
            enabled = true
            includeBuildscript = true
        }

        confusion {
            enabled = true
            includeBuildscript = true
        }

        dependencyPolicy {
            enabled = true
            forbidDynamicVersions = true
            forbidChangingVersions = true
            requireLocking = true
            requireVerification = true
            allowedRepositoryHosts = setOf("repo.maven.apache.org", "plugins.gradle.org", "repo.davils.com")
            checkOutdated = true
            maxMajorBehind = 0
        }

        workspace {
            enabled = true
            alignVersions = true
        }

        aggregate {
            enabled = isRoot
            members = setOf(
                ":",
            )
        }

        reports {
            formats = ReportFormat.entries.toSet()
            ingestQuality = true
        }
    }
}
