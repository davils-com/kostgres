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

import java.time.Duration

plugins {
    id("kostgres.base")
}

kreate {
    assurance {
        standards {
            enabled = true
            reviewEvery = Duration.ofDays(365)

            inventory {
                includes.set(setOf("*.md", "kostgres-*/src/**"))
            }

            rfc(5802) {
                note = "SCRAM: the password authentication pgjdbc runs for kostgres, which requires it and refuses " +
                    "every weaker method."
            }
            rfc(5929) {
                note = "TLS channel bindings: tls-server-end-point binds the SCRAM exchange to the certificate of " +
                    "the server when channel binding is preferred or required."
            }
            rfc(7677) {
                note = "SCRAM-SHA-256: the only password mechanism kostgres lets a connection authenticate with."
            }
            rfc(8446) {
                note = "TLS 1.3: the version every connection of kostgres negotiates through krypt-tls."
            }
            rfc(9562) {
                note = "UUID version 7: the time-ordered keys of the tables of kostgres-exposed and kostgres-outbox."
            }
            github("pgjdbc/pgjdbc") {
                note = "The PostgreSQL JDBC driver kostgres seals: its connection properties, its socket factory and " +
                    "its COPY and notification API."
            }
            github("brettwooldridge/HikariCP") {
                note = "The connection pool behind every pool of kostgres, configured from properties only."
            }
            github("flyway/flyway") {
                note = "The migration engine of kostgres-migration, fed from a migration source instead of a scan."
            }
            github("JetBrains/Exposed") {
                note = "The query layer of kostgres-exposed, run inside the transactions of kostgres."
            }
            unicode {
                note = "Untrusted names, server messages and texts are shown through SafeText of Kore."
            }
        }
    }
}
