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
        description = "Test support for code built on Kostgres: an in-memory certificate authority for TLS and mTLS, " +
            "transactions without a server, scripted failures and recorded statements. Never on a production class " +
            "path."
    }
}

dependencies {
    api(project(":kostgres-core"))
    api(libs.krypt.tls)
    api(libs.krypt.authority)
    api(libs.krypt.x509)
    api(libs.krypt.primitive)
    api(libs.krypt.keystore)
    api(libs.kotlinx.coroutines.core)
}
