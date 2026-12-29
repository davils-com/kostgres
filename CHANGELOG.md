# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Changed

- kotlinx-datetime 0.9.1, which fixes time zones on Android only.

## 2.0.1 - 2026-12-29

### Changed

- **Kostgres builds on Kore 3.5.0, konfetti 2.1.2, kollect 3.1.0, kontinuity 3.1.0, knot 4.0.1, konnect 2.3.0,
  krypt 2.1.1, Kreate 5.12.2 and the pipeline of kotlin-workflow 2.2.0.** The API of Kostgres is unchanged.
- A build of main and a release no longer wait for a macOS runner. develop still runs the unit tests on macOS when a
  runner is free.

### Fixed

- **The gauges of the pools and the replicas work for several databases on one registry.** `kostgres.pool.connections`,
  the lag and the delay of a replica were read through a callback of which kollect keeps the first per name, so the
  second database of a process had no gauges and a closed one was read on. A database now writes its gauges itself every
  five seconds and removes them when it closes. Databases of one registry need names of their own.
- **`kostgres-notification` and `kostgres-outbox` run with kontinuity 3.1.0 on the module path.** They took the random
  numbers of their backoff from a package that kontinuity no longer exports and now take them from Kore
  ([#6](https://github.com/davils-com/kostgres/issues/6)).

## 2.0.0 - 2026-12-23

### Added

- **`logger` in the description of a database.** It takes any `Logger` of kore-kheck and writes what `kostgres-kheck`
  derived from the events, without an event bus. Notifiers log a lost and a restored connection, relays when they
  cannot claim messages, when they can again and every message that becomes a dead letter.
- **`failures` in the description of a database.** The failure handler of Knot receives the unexpected failures of the
  loops in the background: the renewal of the credentials, the check of the replicas, elections, notifiers and relays.
  A loop that keeps failing is reported once until it recovers.
- **`RecordingLogger` and `LoggedRecord` in `kostgres-testing`**, for tests that check what a database logs.

### Changed

- **Breaking: the shutdown moved into the modules it stops.** `postgres(database)` is part of `kostgres-core`,
  `notifier(notifier)` of `kostgres-notification` and `relay(relay)` of `kostgres-outbox`. The phases, the names of
  the tasks and the timeouts are those of 1.0.0.
- **Breaking: krypt 2.0.0 offers only hybrid post-quantum key exchanges by default.** PostgreSQL 18 accepts only
  classical ones out of the box, so a handshake fails until the server accepts `X25519MLKEM768` or the `TlsContext`
  names a classical group.
- **A cancellation that the driver, the pool or a scheduled task of the pool throws is contained.** Code that does
  not suspend runs through `isolated` of Kore instead of `contained`, which Kore 3.0.0 removed, so such a cancellation
  is a failure of the call instead of ending the calling coroutine silently.
- **Kostgres builds on Kore 3.4.1, konfetti 2.1.1, kollect 3.0.0, kontinuity 3.0.0, Konnect 2.1.0, Knot 4.0.0,
  krypt 2.0.0, Exposed 1.6.2, Flyway 13.15.0 and kotlinx-datetime 0.9.0**, with Kotlin 2.5.0, Kreate 5.12.0,
  Gradle 9.9.4 and the pipeline of kotlin-workflow 2.2.0, which also runs the unit tests on Windows and macOS.
- **Kostgres takes part in local development with Kreate 5.12.0.** A build of a Davils library installed with
  `kreateLocalPublish` on the same machine replaces the release; the pipeline removes the trust rule for local builds
  before every CI build.

### Removed

- **Breaking: `kostgres-shutdown`**, whose functions moved as described above.
- **Breaking: `kostgres-kheck`** with `EventBus.logDatabaseEvents` and `Logger.log(DatabaseEvent)`. Set `logger` in the
  description of the database instead.

### Fixed

- **A provider of credentials that throws no longer ends a notifier.** The exception ended the coroutine of the
  listener and, without a supervisor, the scope it ran in; the listener now tries again. The same holds for every
  unexpected failure of an election or a relay.
- **No connection outlives a rotation of the TLS material.** The pool fills itself in the background, and a connection
  whose handshake began before `rotateTls` could join it afterwards and serve calls with the old certificate. Such a
  connection is now replaced when it is borrowed.

### Migration

- Remove `com.davils:kostgres-shutdown` and import `com.davils.kostgres.core.postgres`,
  `com.davils.kostgres.notification.notifier` and `com.davils.kostgres.outbox.relay` instead of
  `com.davils.kostgres.shutdown.*`.
- Remove `com.davils:kostgres-kheck` and the call of `logDatabaseEvents`, and set `logger = ...` in `postgres { }`. A
  logger from kheck 3.0.0 or later implements this API. The loggers keep their names below `kostgres`, so pass the root
  logger, not one named `kostgres`.
- Add the hybrid group to the server, such as `ssl_groups = 'X25519MLKEM768:X25519:prime256v1'`, which needs OpenSSL 3.5
  or newer, or name the classical group in the `TlsContext`, such as
  `namedGroups = listOf(NamedGroup.X25519MlKem768, NamedGroup.X25519)`.

## 1.0.0 - 2026-11-28

### Added

- **`kostgres-core`, the database.** A sealed connection path that builds every driver property itself and never goes
  through `DriverManager`, so nothing is read from the file system; TLS 1.3 through a krypt `TlsContext` that
  verifies the host or pins its key, with rotation at runtime; password, token and client certificate credentials
  with renewal; HikariCP pools on the dispatcher of the caller with one admission budget and a borrow that fails fast
  on a refused connect; a handshake that refuses old servers, foreign encodings, backslash escapes in string
  literals, roles under tenancy that are or may become privileged and read-only primaries; host failover.
- **Transactions as values.** `transaction`, `read` and `committed` return an `Outcome` with a classified
  `DatabaseFailure`; retries with kontinuity only where the server rolled back, never after an uncertain commit or a
  consumed input; joined transactions, savepoints, deadlines, timeouts and `application_name` labels.
- **Statements.** Named parameters bound as values, identifiers quoted once, batches, collected queries with a limit,
  cursors as a `Flow`, COPY through kotlinx-io, advisory locks, session locks, leader elections, replicas with lag and
  delay limits, read-your-writes, row and schema tenancy, the PgBouncer profile, events, meters, spans, health and
  drain.
- **`kostgres-exposed`.** Exposed inside the transactions of Kostgres, PostgreSQL columns for `inet`, `cidr`,
  `citext`, `ltree`, `tsvector` and instants, `KostgresTable` with a uuidv7 identity and stamps, keyset paging by one
  key or two and row streams.
- **`kostgres-migration`.** A migrator of Flyway fed from a `MigrationSource`, in memory or from named class path
  resources, on a dedicated owner connection, with plan, validation, drift kinds, health and tenants.
- **`kostgres-notification`.** `NOTIFY` inside a transaction and `LISTEN` as a flow with lag signalling and reconnects.
- **`kostgres-outbox`.** A transactional outbox: messages ordered by topic and key in commit order, competing relays
  with leases and backoff, dead letters with requeue and an inbox for processing a message once.
- **`kostgres-shutdown`, `kostgres-kheck` and `kostgres-environment`.** The database, relays and notifiers in the
  orderly shutdown of Knot, the events of a database as logs of kheck, and a database described from the `PG*`
  variables of libpq.
- **`kostgres-testing` and `kostgres-bom`.** Scripted transactions and an in-memory certificate authority for tests,
  and one version for every module.
