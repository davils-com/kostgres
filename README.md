# kostgres

Kostgres is the PostgreSQL library of [Davils](https://davils.com) for Kotlin on the JVM: a sealed connection path
over the PostgreSQL JDBC driver and HikariCP, coroutine-native transactions with typed failures, replicas, tenancy,
advisory locks and leader election, COPY and cursors, [JetBrains Exposed](https://github.com/JetBrains/Exposed)
inside those transactions, [Flyway](https://github.com/flyway/flyway) migrations fed from a source instead of a scan,
`LISTEN` and `NOTIFY` as a flow and a transactional outbox. It is built on
[Kore](https://github.com/davils-com/kore), [krypt](https://github.com/davils-com/krypt),
[kontinuity](https://github.com/davils-com/kontinuity), [Konnect](https://github.com/davils-com/konnect),
[kollect](https://github.com/davils-com/kollect), [konfetti](https://github.com/davils-com/konfetti) and
[Knot](https://github.com/davils-com/knot), and it is built for critical infrastructure: TLS 1.3 is on, nothing is
read from the file system and nothing is retried that could already have happened. It is published under the
[Apache License 2.0](LICENSE).

| Module | Artifact | What it holds |
|---|---|---|
| `kostgres-core` | `com.davils:kostgres-core` | The database: configuration, the sealed driver path, TLS, credentials, pools, transactions, statements, cursors, COPY, advisory locks, leader election, replicas, tenancy, failures, telemetry, logs, health, drain and shutdown |
| `kostgres-exposed` | `com.davils:kostgres-exposed` | Exposed inside the transactions of Kostgres: PostgreSQL columns, a table with a uuidv7 identity, keyset paging and row streams |
| `kostgres-migration` | `com.davils:kostgres-migration` | Flyway fed from a `MigrationSource`, in memory or from named class path resources |
| `kostgres-notification` | `com.davils:kostgres-notification` | `NOTIFY` inside a transaction and `LISTEN` as a flow with lag signalling |
| `kostgres-outbox` | `com.davils:kostgres-outbox` | A transactional outbox with competing relays, dead letters and an inbox for processing a message once |
| `kostgres-environment` | `com.davils:kostgres-environment` | A database described from the `PG*` variables of libpq through the environment of Knot |
| `kostgres-testing` | `com.davils:kostgres-testing` | Scripted transactions without a server, a recording logger and an in-memory certificate authority for tests |
| `kostgres-bom` | `com.davils:kostgres-bom` | The bill of materials of every module |

Every module requires JDK 25 and Kotlin 2.4 or newer, and PostgreSQL 18 or newer on the server.

## Installation

Kostgres is published to the Davils repository, not to Maven Central. Declare it for the `com.davils` group only:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://repo.davils.com/releases") }
            filter { includeGroupAndSubgroups("com.davils") }
        }
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts
dependencies {
    implementation(platform("com.davils:kostgres-bom:2.0.0"))
    implementation("com.davils:kostgres-core")
    testImplementation("com.davils:kostgres-testing")
}
```

## A database

A database is described once and opens its pools lazily. TLS needs a client `TlsContext` of krypt, which also holds
the trust anchors; Kostgres never reads the trust store of the JDK or a file.

```kotlin
val database = postgres(scope, Dispatchers.IO) {
    applicationName = "billing"
    endpoint {
        host = "db.internal"
        database = "billing"
        failover("db-standby.internal")
    }
    tls { context = clientContext }
    credentials("billing", SecretText.of(password))
    replicas {
        replica("db-replica.internal")
        preference = ReadPreference.ReplicaPreferred
    }
}
```

krypt offers only hybrid post-quantum key exchanges unless the context names others, while PostgreSQL 18 accepts only
classical ones out of the box, so such a server refuses the handshake. Let the server take the hybrid group, which
needs OpenSSL 3.5 or newer:

```
ssl_groups = 'X25519MLKEM768:X25519:prime256v1'
```

Where the server cannot be changed, name the classical group in the context. A recorded connection can then be
decrypted once a quantum computer breaks X25519:

```kotlin
val clientContext = TlsContext(
    tls(TlsRole.Client, crypto) {
        namedGroups = listOf(NamedGroup.X25519MlKem768, NamedGroup.X25519)
        trust { anchors = trustAnchors }
    },
)
```

Every call returns an `Outcome` instead of throwing. A failure is a `DatabaseFailure`, classified as transient,
uncertain or permanent; a transaction is retried only where its work cannot have happened yet.

```kotlin
val created = database.transaction(options = { operation = "create-user" }) {
    val insert = statement("insert into users (email) values (:email) returning id") { text(name = "email", value = email) }
    single(insert) { row -> row["id", SqlType.Int8] }.bind()
}

val failure = (created as? Outcome.Failure)?.failure as? DatabaseFailure.Server
val isTaken = failure?.condition == Condition.UniqueViolation
```

Reads run on a replica when the options allow it, `rows` streams through a cursor, `copyIn` and `copyOut` move data
in bulk, `lock` and `tryLock` take advisory locks of the transaction, and `database.sessionLock` and
`database.leader` hold locks and leaderships across transactions.

## Exposed

```kotlin
object Users : KostgresTable(Identifier("users")) {
    val email = citext("email").uniqueIndex()
    val address = inet("address").nullable()
}

val exposed = database.exposed()
exposed.transaction { Users.insert { row -> row[email] = "ada@example.org" } }
val page = exposed.read { Users.selectAll().page(first = Users.createdAt, second = Users.id) { row -> row[Users.email] } }
```

Inside a transaction of Kostgres, `exposed.run(this) { }` lets Exposed and Kostgres statements commit together.

## Migrations

```kotlin
val migrator = database.migrator(
    inMemory {
        sql(version = "1", description = "create users") { "create table users (id bigint primary key)" }
    },
) { owner = Credentials.Password("billing_owner", SecretText.of(ownerPassword)) }

migrator.migrate()
```

`classpath(loader, names)` reads exactly the named resources; nothing scans the class path or the file system.

## Notifications

```kotlin
val notifier = database.notifier(scope)
notifier.listen(setOf(Identifier("orders"))).getOrNull()?.collect { notification -> println(notification) }
database.transaction { notify(Identifier("orders"), "created").bind() }
```

## Outbox

```kotlin
val outbox = database.outbox()
outbox.migrator(grantee = Identifier("billing")) { owner = schemaOwner }.migrate()

database.transaction {
    outbox.enqueue(this, OutboxMessage(topic = "orders", key = orderId, payload = body)).bind()
}

val relay = outbox.relay(scope) { delivery -> broker.send(delivery.message.topic, delivery.message.payload) }

val inbox = outbox.inbox("shipping")
database.transaction { if (inbox.once(this, delivery.id).bind()) ship(delivery) }
```

Messages of one topic and key are published in the order their transactions committed, at least once; a message the
relay gave up on becomes a dead letter that `requeue` puts back.

## Logs and failures

```kotlin
val database = postgres(scope, Dispatchers.IO) {
    applicationName = "billing"
    logger = applicationLogger
    failures = failureHandler
}
```

The database logs to the `logger` it is given, any `Logger` of `kore-kheck` such as one of
[kheck](https://github.com/davils-com/kheck), and to none by default. It needs no event bus. The records go to
`kostgres` and its children `pool`, `node`, `transaction`, `leadership`, `background`, `notification` and `outbox`, and
carry names, kinds and SQLSTATE codes only, never a secret, a parameter, a payload or the text of the server.

An unexpected failure of a loop in the background, such as the renewal of the credentials, the check of the replicas,
an election, a notifier or a relay, never ends that loop. It is logged by its class and handed to the `FailureHandler`
of Knot as `FailureOrigin.Component`, such as `postgres-outbox-relay`, once until the loop recovers. Failures a call
returns stay with the caller. The application closes the handler.

## Shutdown and the environment

```kotlin
val shutdown = shutdown(scope) {
    relay(relay)
    notifier(notifier)
    postgres(database)
}

val fromEnvironment = postgres(scope, Dispatchers.IO) {
    applicationName = "billing"
    fromEnvironment(Environment.SYSTEM, configureTls = { context = clientContext })
}
```

## Tests

```kotlin
val transactions = ScriptedTransactions {
    on("select email from users where id = :id") { rows(mapOf("email" to "ada@example.org")) }
}
val repository = UserRepository(transactions)
repository.emailOf(1) shouldBe "ada@example.org"
transactions.statements.single().values shouldBe listOf(1L)
```

## License

Copyright 2026 Davils. Licensed under the Apache License, Version 2.0.
