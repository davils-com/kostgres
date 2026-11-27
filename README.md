# kostgres

Kostgres is the PostgreSQL library of [Davils](https://davils.com) for Kotlin on the JVM: a sealed connection path
over the PostgreSQL JDBC driver and HikariCP, coroutine-native transactions with typed failures, replicas, tenancy,
advisory locks and leader election, COPY and cursors, [JetBrains Exposed](https://github.com/JetBrains/Exposed)
inside those transactions, [Flyway](https://github.com/flyway/flyway) migrations fed from a source instead of a scan,
`LISTEN` and `NOTIFY` as a flow and a transactional outbox. It is built on
[Kore](https://github.com/davils-com/kore), [krypt](https://github.com/davils-com/krypt),
[kontinuity](https://github.com/davils-com/kontinuity), [Konnect](https://github.com/davils-com/konnect),
[kollect](https://github.com/davils-com/kollect) and [konfetti](https://github.com/davils-com/konfetti), and it is
built for critical infrastructure: TLS 1.3 is on, nothing is read from the file system and nothing is retried that
could already have happened.

## License

Copyright 2026 Davils. Licensed under the Apache License, Version 2.0.
