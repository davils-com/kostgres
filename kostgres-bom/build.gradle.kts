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
    id("kostgres.bom")
}

kreate {
    project {
        description = "The bill of materials of Kostgres: one version for every Kostgres module."
    }
}

dependencies {
    constraints {
        api(project(":kostgres-core"))
        api(project(":kostgres-migration"))
        api(project(":kostgres-notification"))
        api(project(":kostgres-outbox"))
        api(project(":kostgres-exposed"))
        api(project(":kostgres-shutdown"))
        api(project(":kostgres-kheck"))
        api(project(":kostgres-environment"))
        api(project(":kostgres-testing"))
    }
}
