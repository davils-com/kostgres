# Security Policy

## Supported Versions

Security fixes are released for the latest minor version of the current major release.

| Version | Supported |
|---------|-----------|
| 2.0.x   | Yes       |
| < 2.0   | No        |

## Reporting a Vulnerability

**Do not open a public issue for a security problem.**

Report it privately through GitHub's
[private vulnerability reporting](https://github.com/davils-com/kostgres/security/advisories/new),
or by email to development@davils.com.

Please include:

- the affected Kostgres version, module, PostgreSQL version and JDK,
- a description of the impact — what an attacker gains,
- the steps to reproduce it, ideally as a minimal Kotlin snippet or test,
- any mitigation you are already aware of.

We acknowledge a report within three working days and agree on a disclosure date with you.

## Threat Model

Kostgres is a library: it runs with the privileges of the application that uses it and talks to PostgreSQL servers
the application names. It treats as untrusted everything that does not come from the code of the application: the
network between the application and the server, the answers of the server, the text of server messages, identifiers,
channel names, notification payloads, outbox messages and migration scripts read from a source.

Kostgres guarantees:

- **No connection without TLS 1.3**, unless the application switches TLS off explicitly, and no password over a
  connection without TLS. Trust comes from the krypt `TlsContext` the application hands in; the trust store of the
  JDK is never read implicitly. The context must verify the host name of the server or pin its key, and a context
  that still offers TLS 1.2 is reported. Kostgres never adds a key exchange to the context: krypt offers only hybrid
  post-quantum groups unless the application names classical ones.
- **Only SCRAM-SHA-256 or a client certificate** authenticates a connection; the driver refuses a server that asks
  for a weaker method.
- **Nothing is read from the file system.** Kostgres opens every connection itself, with properties it builds
  completely and without defaults, and never through `DriverManager` or `Driver.connect`. The driver therefore never
  loads `org/postgresql/driverconfig.properties`, never reads `.pgpass` or `pg_service.conf`, never parses arguments
  out of a URL and never falls back to the files in `~/.postgresql`, because every TLS connection uses the socket
  factory of Kostgres. A pool refuses to start while the system property `hikaricp.configurationFile` is set, and
  Flyway reads only the scripts of a `MigrationSource`.
- **No SQL from input.** Values are bound parameters; names are `Identifier`s, checked against a strict rule and
  quoted once.
- **No secret in telemetry.** Passwords are `SecretText`s of krypt; events, spans, meters and failures carry neither
  parameter values nor payloads nor the text of server messages, unless the application switches the diagnostics on,
  and then only escaped through `SafeText`. Log records never carry them, whether the diagnostics are on or not; an
  unexpected exception is logged by its class only.
- **No repetition of work that left the process.** A commit whose result is unknown, a statement timeout and a block
  that consumed an input which cannot be replayed are never retried.
- **The environment never points Kostgres at a file.** `kostgres-environment` reads only variables that hold a value,
  never `PGPASSFILE`, `PGSERVICEFILE`, `PGSERVICE` or the TLS file variables, accepts `PGSSLMODE` only as
  `verify-full` or `disable`, and still needs the opt-in in code before a password travels without TLS.
- **Foreign libraries stay quiet and contained.** Exposed runs without a statement logger and cannot commit, roll back
  or close the connection it borrows; Flyway reads only the scripts of its source; the outbox stores the class of a
  failed delivery, never its message.
- **Tenancy fails closed.** With tenancy on, a role that is a superuser or may bypass row level security, or that may
  switch to such a role with `SET ROLE`, is refused on every new connection; so is a server that reads backslashes in
  string literals as escapes. A transaction without a tenant, one whose schema does not exist, or one that joins a
  transaction of another tenant, fails.

## Scope

The following are **in scope**:

- a way to make Kostgres connect without TLS, with a weaker authentication or to a server it should not trust,
- a way to make Kostgres, the driver, the pool or Flyway read a file,
- SQL injection through any API of Kostgres,
- a secret, a parameter value, a payload or an unescaped server message in an event, span, meter, log record, failure or
  `toString`,
- a retry that repeats a committed transaction or an input that cannot be replayed,
- a transaction that runs for another tenant than its caller, or without one where tenancy is on,
- input or answers that make Kostgres use unbounded memory or CPU or crash with an unexpected exception.

The following are **not** vulnerabilities in Kostgres:

- a vulnerability in the JDK, PostgreSQL, the JDBC driver, HikariCP, Exposed, Flyway or a Davils library — report
  those to the respective project,
- SQL an application writes itself and runs through a statement or Exposed, and the row level security policies it
  writes,
- the content of migration scripts, which an application trusts by putting them into its source,
- `kostgres-testing` on a production class path; its values are fixed by design.

## Known Limitations

- **HikariCP opens and closes connections on threads of its own executors.** Kostgres runs the housekeeping of every
  pool, its keepalive, lifetime and leak checks, as coroutines on the dispatcher the application hands in, and gives
  HikariCP a factory of virtual threads named `kostgres-<pool>-<n>` for the executors it always builds itself, so no
  platform thread is started on behalf of Kostgres.
- **HikariCP logs what the driver reports.** HikariCP writes its warnings about connections that failed to open or
  to validate through SLF4J, with the message of the driver, which may quote the server. Kostgres cannot keep these
  messages out of the log; route the logger `com.zaxxer.hikari` to a sink that may hold them, or raise its level.
- **The failure handler gets the original exception.** The `FailureHandler` an application sets receives an unexpected
  exception of a loop in the background as it was thrown. Its message may quote the server or the provider of the
  credentials, so the sinks of the handler must be fit to hold it.
- **Cancel requests travel without TLS.** PostgreSQL defines the cancel request as a separate connection that
  carries only the process id and the secret key of the session; the driver sends it without TLS. Someone who reads
  the network can therefore cancel a running statement, but neither read nor change data.
- **The password reaches the driver as a string.** The JDBC driver accepts a password only as a `String`. Kostgres
  reveals the `SecretText` for the moment the driver opens a connection and keeps no copy, but the driver and the
  garbage collector decide how long that string lives.
- **Row tenancy relies on the policies of the application.** Kostgres sets the tenant for every transaction and
  refuses roles that bypass row level security; whether a table is protected is decided by its policies, and a table
  that the role of the database owns is exempt from them unless it forces row level security.

## Verifying a Release

Releases are published to `https://repo.davils.com/releases` and signed with the release key of Davils, fingerprint
`36F578E8AD2D4391E0FA6C18154C625FAD370063`, so a consumer can pin it as a `trusted-key` in its own
`gradle/verification-metadata.xml`. A release also carries a signed build provenance attestation made by the GitHub
Actions run that built it:

```bash
gh attestation verify kostgres-core-2.0.0.jar --repo davils-com/kostgres --signer-repo davils-com/kotlin-workflow
```

Snapshots in `https://repo.davils.com/snapshots` are neither signed nor attested and are not meant for production.
