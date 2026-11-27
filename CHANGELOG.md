# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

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
