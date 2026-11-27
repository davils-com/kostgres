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
    id("kostgres.jvm-library")
}

kreate {
    project {
        description = "Kostgres in the orderly shutdown of Knot: relays and notifiers stop with the components of " +
            "the application, then the database drains its connections and closes."
    }
}

dependencies {
    api(project(":kostgres-core"))
    api(libs.knot.shutdown)
    compileOnly(project(":kostgres-outbox"))
    compileOnly(project(":kostgres-notification"))
}

configurations.matching { configuration -> configuration.name == "unitTestImplementation" }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kostgres-outbox")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kostgres-notification")))
}

configurations.matching { configuration -> configuration.name == "integrationTestImplementation" }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kostgres-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kostgres-outbox")))
}
