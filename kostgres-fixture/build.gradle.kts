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

plugins {
    id("kostgres.fixture")
}

kreate {
    project {
        description = "The integration harness of Kostgres: PostgreSQL, TLS, replication and PgBouncer through " +
            "Testcontainers, with certificates issued in memory. It is never published."
    }
}

dependencies {
    api(project(":kostgres-core"))
    api(project(":kostgres-testing"))
    api(libs.testcontainers)
    api(libs.kotlinx.coroutines.core)
    constraints {
        api(libs.commons.codec) {
            because("Testcontainers brings commons-codec 1.19.0, affected by CVE-2026-119078 before 1.23.0")
        }
    }
}
