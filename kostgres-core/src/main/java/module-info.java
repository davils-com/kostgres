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

/**
 * The PostgreSQL database of Kostgres: a sealed connection path over the PostgreSQL JDBC driver and HikariCP with TLS
 * through krypt, coroutine-native transactions with typed failures, statements, cursors, COPY, advisory locks, leader
 * elections, replicas and tenancy.
 */
@SuppressWarnings({"requires-automatic", "requires-transitive-automatic"})
module com.davils.kostgres.core {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive kotlinx.io.core;
    requires transitive kotlinx.datetime;
    requires transitive java.sql;
    requires transitive com.davils.kore.core;
    requires transitive com.davils.kore.kheck;
    requires transitive com.davils.knot.failure;
    requires transitive com.davils.knot.shutdown;
    requires transitive com.davils.krypt.core;
    requires transitive com.davils.krypt.keystore;
    requires transitive com.davils.krypt.x509;
    requires transitive com.davils.krypt.tls;
    requires transitive com.davils.kontinuity.core;
    requires transitive com.davils.kontinuity.retry;
    requires transitive com.davils.kontinuity.circuitbreaker;
    requires transitive com.davils.kontinuity.bulkhead;
    requires transitive com.davils.konnect.core;
    requires transitive com.davils.konnect.internetprotocol;
    requires transitive com.davils.kollect.core;
    requires transitive com.davils.konfetti.core;
    requires org.postgresql.jdbc;
    requires com.zaxxer.hikari;

    exports com.davils.kostgres.core;
    exports com.davils.kostgres.core.connection;
    exports com.davils.kostgres.core.copy;
    exports com.davils.kostgres.core.credentials;
    exports com.davils.kostgres.core.endpoint;
    exports com.davils.kostgres.core.failure;
    exports com.davils.kostgres.core.lock;
    exports com.davils.kostgres.core.name;
    exports com.davils.kostgres.core.pool;
    exports com.davils.kostgres.core.replica;
    exports com.davils.kostgres.core.resilience;
    exports com.davils.kostgres.core.statement;
    exports com.davils.kostgres.core.telemetry;
    exports com.davils.kostgres.core.tenancy;
    exports com.davils.kostgres.core.tls;
    exports com.davils.kostgres.core.transaction;
    exports com.davils.kostgres.core.internal.tls to org.postgresql.jdbc;
}
