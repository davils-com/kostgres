# AGENTS.md

Binding rules for every agent and every person working in this repository. Kostgres is the PostgreSQL library of
Davils: a sealed connection path over the PostgreSQL JDBC driver and HikariCP, coroutine-native transactions with
typed failures, replicas, tenancy, advisory locks and leader election, COPY and cursors, JetBrains Exposed inside
those transactions, Flyway migrations fed from a source instead of a scan, `LISTEN` and `NOTIFY` as a flow and a
transactional outbox, in Kotlin on the JVM. It is built on Kore, krypt, kontinuity, Konnect, kollect, konfetti and
Knot and follows their rules: it reports through events, meters, spans and health, logs through the logging API of
Kore (kore-kheck) and hands unexpected failures to the failure handler of Knot. It is published under the Apache
License 2.0 and is built for critical infrastructure, with security and correctness first.

## Repository

| Module | Artifact | Purpose |
|---|---|---|
| `kostgres-core` | `com.davils:kostgres-core` | The database: configuration, the sealed driver path, TLS through krypt, credentials, pools, handshake, transactions, statements, cursors, COPY, advisory locks, leader election, replicas, tenancy, the PgBouncer profile, failures, telemetry, logs, health, drain and the shutdown through Knot |
| `kostgres-exposed` | `com.davils:kostgres-exposed` | JetBrains Exposed inside the transactions of the core: the bridge, columns, tables, keyset paging and row streams |
| `kostgres-migration` | `com.davils:kostgres-migration` | The migrator: Flyway fed from a `MigrationSource`, in memory or from named class path resources, never from a scan |
| `kostgres-notification` | `com.davils:kostgres-notification` | `NOTIFY` inside a transaction and `LISTEN` as a flow with lag signalling |
| `kostgres-outbox` | `com.davils:kostgres-outbox` | Optional transactional outbox with a relay and an inbox for idempotent processing |
| `kostgres-environment` | `com.davils:kostgres-environment` | Optional configuration of a database from the `PG*` variables through the environment of Knot |
| `kostgres-testing` | `com.davils:kostgres-testing` | Test support for code built on Kostgres: an in-memory certificate authority for TLS and mTLS, transactions without a server, scripted failures, recorded statements and a recording logger; never on a production class path |
| `kostgres-fixture` | - | The one integration harness of this repository: PostgreSQL, TLS and streaming replication through Testcontainers, with certificates issued in memory; never published |
| `kostgres-bom` | `com.davils:kostgres-bom` | The bill of materials: one version for every published Kostgres module |
| `build-logic` | - | One convention plugin per Kreate concern, composed by `kostgres.jvm-library` for a library module, `kostgres.fixture` for the harness, `kostgres.bom` for the BOM and `kostgres.root` for the root project; they hold nothing but `plugins { }` and `kreate { }` |

`kostgres-core` builds on `kore-core`, `kore-kheck`, `knot-shutdown`, `knot-failure`, `krypt-core`, `krypt-tls`,
`kontinuity-retry`, `kontinuity-circuit-breaker`, `kontinuity-bulkhead`, `konnect-core`, `konnect-internet-protocol`,
`kollect-core`, `konfetti-core`, `kotlinx-coroutines-core` and `kotlinx-io-core`, and keeps the PostgreSQL JDBC driver
and HikariCP to itself. Every other module builds on `kostgres-core`; `kostgres-exposed` adds Exposed and
`kostgres-migration` keeps Flyway to itself. `knot-environment` is reached only through the optional
`kostgres-environment`. Logs go only through the API `kore-kheck`, in main and test code alike, never through an
implementation such as kheck. The code is ported from the PostgreSQL adapter of an internal Davils project and
hardened on the way.

The root package of a module is `com.davils.kostgres.<module without kostgres- and without hyphens>`, such as
`com.davils.kostgres.core` or `com.davils.kostgres.notification`. Its Java module, declared in
`src/main/java/module-info.java`, has the same name and exports only packages with public API, never an `internal`
package. A module that builds on a library without a Java module of its own, such as `kostgres-migration` on Flyway,
has no descriptor and ships the same name as the `Automatic-Module-Name` of its jar, since a named module cannot read
the class path.

Validation, violations, builders, outcomes and the `Davils*` annotations come from Kore (`com.davils.kore.core`),
secrets and TLS from krypt, resilience from kontinuity, addresses and ports from Konnect, meters, spans and health
from kollect and events from konfetti. Kostgres never builds a second one of these.

## Targets

Every module is a plain JVM library on JDK 25, built with `kostgres.jvm-library`, because the JDBC driver, the pool,
Exposed and Flyway exist only there. Code lives in `src/main/kotlin`, tests in `src/unitTest/kotlin` and, where they
need a server, in `src/integrationTest/kotlin`.

## Verify

```bash
./gradlew check
```

Nothing is done until it is green. `check` compiles with warnings as errors (Kotlin with progressive mode and extra
warnings, javac with `-Xlint:all -Werror`), runs Detekt with type resolution, the Kreate rule set and `allRules` over
the main and the test sources, both test suites, Kover verification at 97 % of lines, branches and instructions, the
API and semver check, the license header check, the changelog check, every Trivy scan, the standards audit and the
Kreate assurance gate, which blocks on every finding. The gate reads OSV.dev and deps.dev and Trivy downloads its
database, so `check` needs the network. The integration tests start PostgreSQL through Testcontainers
and need a Docker daemon; the pipeline always has one. The build runs on JDK 25;
`gradle/gradle-daemon-jvm.properties` pins the daemon to it and toolchains are never downloaded.

## Code rules

Enforced by Detekt with the Kreate rule set, the `libraries` rule set, `allRules` and warnings as errors, without a
baseline, for main and test sources alike. Build scripts and `build-logic` follow the same rules, although Detekt does
not analyse them.

- **License header first.** Every `.kt`, `.kts`, `.java`, `.properties`, `.sql` and YAML file starts with the Apache
  2.0 header, byte for byte as in the existing files; only the files Gradle generates in `gradle/` are exempt.
- **No comments.** No `//`, no `/* */` other than the license header. Names, types and tests carry the intent.
- **KDoc on public API only**, with `@param`, `@return`, `@throws` and `@since`, and never on internal or private
  declarations; protected members of public open or abstract classes are API and get KDoc. A new declaration gets the
  version it first ships in; existing `@since` values never change. KDoc states what a caller must know: behaviour on
  invalid input, the limits that apply, thread safety, what is retried and every security consideration.
- **No `else`.** Return early; a `when` over a sealed type or an enum is exhaustive without `else ->`. At most two
  `return` statements per function.
- **At most two chained calls.** Name intermediate results and computed conditions.
- **Named arguments** for every call with more than three arguments or with several arguments of one type.
- **One top-level type per file**, named after it; a file of functions is named after its role.
- **No package for a single file**, except the root package and `internal` packages.
- **No `!!`, no `lateinit`.** Model absence as a type or return early.
- **Explicit API.** Everything is `internal` unless a consumer needs it. API shared between the modules of Kostgres
  but not meant for consumers is public and carries `@DavilsInternal`.
- **Names.** No type, file, function or property carries the name of the library or of PostgreSQL as a prefix:
  `Database`, `Transaction` and `SqlState`, never `KostgresDatabase` or `PostgresTransaction`. The package says where a
  declaration comes from. Where a name meets a foreign type of the same name, the foreign type is imported with an
  alias. The ids of the Gradle plugins in `build-logic` keep their `kostgres.` prefix.
- **Immutable values.** Public types are immutable; public collections are built with `immutableList()` and the like.
- **No public `data class`.** Write a regular class with `equals`, `hashCode` and `toString`; `value class` stays
  allowed.
- **Explicit return types** on public functions with an expression body or a result; a block body that returns
  nothing omits `: Unit`.
- **Kotlin first**, Java only where Kotlin offers no equivalent. Atomics come from `kotlin.concurrent.atomics`,
  through a local `@OptIn(ExperimentalAtomicApi::class)`. Experimental Kotlin API never appears in a public signature.
- **Configuration is a DSL** on `ValidatingBuilder` of Kore with `@DavilsDsl`; every setter calls `checkOpen()`,
  every rule reports under the path of its property with a stable `ViolationCode` of `ViolationCodes`, and every
  problem of a configuration is reported at once.
- **Expected failures are values.** Every call that reaches the server returns an `Outcome` of Kore with a
  `DatabaseFailure`; exceptions are left to programming errors and to failures of the code a caller hands in.
- **Foreign code is contained.** Every call into the driver, the pool, Exposed and Flyway runs inside `isolated` or
  `attempted` of Kore or calls `rethrowIfFatal()` first in its `catch`.
- **Nothing global.** No mutable singletons, no static configuration, no threads or timers of the library's own: every
  coroutine runs in the scope and on the dispatcher the caller hands in. The TLS context of a connection travels in
  the connection properties to the socket factory the driver creates by reflection, never through a registry.
- **Logs only to the logger of the configuration.** The core writes the events of a database through `DatabaseLog`,
  every other module through `Database.background`. A record carries names, kinds, classes and SQLSTATE codes, never a
  secret, a parameter, a payload, the text of the server or the message of an exception, and a logger that throws
  fails nothing.
- **A loop in the background never dies silently.** Each round runs inside `BackgroundLoop.attempt`, which logs an
  unexpected failure and hands it to the failure handler, once until the loop recovers. Expected failures are values
  and never go there. The handler belongs to the application, which closes it.

## Security rules

Everything a caller hands in and everything the server or the network answers may come from an attacker: host names,
identifiers, channel names, SQL parameters, migration scripts, server messages, notification payloads and outbox
messages. Kostgres is built so that a mistake of a caller fails closed.

- **Nothing is read from the file system.** No file, no `.pgpass`, no `pg_service.conf`, no `~/.postgresql`, no
  trust store of the JDK, no configuration file of HikariCP and no `filesystem:` location of Flyway. Every connection
  is opened through `JdbcConnector`, which builds the driver properties completely and without defaults and never
  goes through `DriverManager` or `Driver.connect`, so the driver neither loads `driverconfig.properties` nor parses a
  URL nor looks up a password or a service file. Material comes from memory or through an
  interface the application implements, such as the `MigrationSource` or krypt's material sources.
- **TLS is on and verified.** Every connection speaks TLS 1.3 through a krypt `TlsContext`. Turning TLS off needs an
  explicit opt-in, and sending a password over a connection without TLS is refused by the validation of the
  configuration. Only SCRAM-SHA-256 or a client certificate authenticates a connection.
- **SQL is never put together from input.** Values are bound parameters, and a dynamic name is an `Identifier`,
  checked against a `NameRule` and quoted once. Every place that writes SQL has an injection test.
- **Secrets stay secret.** A password is a `SecretText` of krypt, revealed for the shortest time the driver needs
  and never kept as a `String`. No event, span, meter, message or `toString` carries a secret, a parameter value, a
  payload or the text of a server message unless the application switched the diagnostics on, and then only through
  `SafeText`.
- **Limits before work.** Every input is checked against the `Limits` of its module before work that grows with it;
  nothing is truncated silently, and every limit is tested at the limit and one past it.
- **A retry never repeats what left the process.** Only failures that happened before the commit and that the server
  rolled back are retried; a commit whose result is unknown, a statement timeout and a block that consumed an input
  which cannot be replayed are never retried.
- **Secure randomness only.** No `java.util.Random`, `kotlin.random.Random` or `ThreadLocalRandom`.

## Tests

- Kotest `FunSpec` only, Kotest assertions only, no mocking library; fakes come from `kostgres-testing` or a
  `fixture`.
- One `context` per behaviour or function; test names read as sentences.
- `src/unitTest/kotlin` is fast and isolated: no I/O, no network, no server. The database is built on its internal
  seams with scripted sessions and pools.
- `src/integrationTest/kotlin` runs against real PostgreSQL through `kostgres-fixture`, pinned by digest. A spec that
  needs Docker is guarded by it; the pipeline always provides it.
- A test lives in the package of the code it tests. A fixture lives in the `fixture` folder of the only subpackage
  that uses it, or in the shared `fixture` folder of the area; a `fixture` folder holds at least two files.
  `src/test` is rejected by the build.
- Property tests with adversarial generators for every parser and every security invariant.
- Every change ships with its tests; a fixed weakness ships with a test that would have caught it.

## Build

- Every module applies exactly one plugin, `id("kostgres.jvm-library")`, `id("kostgres.fixture")` or
  `id("kostgres.bom")`, and declares nothing but its description and its dependencies. Detekt, Kover, Kotest, Trivy,
  the compiler and publishing are configured only in `build-logic`, through Kreate.
- `build-logic` holds no Kotlin classes, no tasks of its own and no Gradle API calls beyond reading the version
  catalog. Every plugin in it configures one Kreate concern and applies `kostgres.base`:

  | Plugin | Configures |
  |---|---|
  | `kostgres.base` | The Kreate plugin, the group and the version |
  | `kostgres.dependency-locking` | Strict locking of every configuration |
  | `kostgres.git-hooks` | The Git hooks |
  | `kostgres.trivy` | Every Trivy scan |
  | `kostgres.assurance` | The assurance gate and its `ignore` rules |
  | `kostgres.standards` | The standards Kostgres follows, reviewed into `standards.lock` |
  | `kostgres.platform` | The JDK, the Kotlin compiler and the Java module name |
  | `kostgres.testing` | Kotest and the test suites |
  | `kostgres.integration-testing` | The integration test suite |
  | `kostgres.detekt` | Detekt and its reports |
  | `kostgres.coverage` | Kover and its verification |
  | `kostgres.api-validation` | The API dump and the semver check |
  | `kostgres.docs` | Dokka |
  | `kostgres.publish` | The POM, the release guard and the Davils repository |
  | `kostgres.archives` | The legal files and the manifest of every archive |
  | `kostgres.tool-classpaths` | The version floors on the class paths of the build tools |
  | `kostgres.changelog` | The changelog check |
  | `kostgres.license-header` | The license header check |

- Dependencies are declared in `gradle/libs.versions.toml`. Libraries of JetBrains and of Davils may be added when
  they are needed; every other dependency needs the approval of a maintainer. kontinuity and Konnect are direct
  dependencies of the core, never optional modules, and so are `kore-kheck`, `knot-shutdown` and `knot-failure`. An
  integration with another Davils library that a consumer may not want, such as `knot-environment`, is an optional
  module of its own.
- Only `repo.davils.com` serves `com.davils` and its subgroups, through `exclusiveContent`. Everything else comes from
  Maven Central, except the Gradle plugins only the Gradle Plugin Portal has. Nothing is ever resolved from
  `mavenLocal()`; a local build installed by `kreateLocalPublish` comes only through the repository the Kreate
  settings plugin declares, and only while local mode is on, never in CI.
- After a dependency changes, refresh the locks and the verification metadata and review what changed:

  ```bash
  ./gradlew kreateResolveAndLockAll :build-logic:dependencies --write-locks --no-configuration-cache
  ```

  ```bash
  ./gradlew --write-verification-metadata pgp,sha256 --export-keys --no-configuration-cache check
  ```

- Kostgres builds only with released versions of Kreate and the Davils libraries. `gradle/verification-metadata.xml`
  trusts `com.davils` artifacts only by the signature of the Davils release key
  `36F578E8AD2D4391E0FA6C18154C625FAD370063`. The one exception for unsigned builds is the exact trust rule of Kreate
  for `-local-SNAPSHOT` builds, which the pipeline removes before every CI build; no other trust rule for unsigned or
  snapshot artifacts is ever added.
- A finding of the assurance gate that is a known, harmless property of a dependency gets an `ignore` rule in
  `build-logic/src/main/kotlin/kostgres.assurance.gradle.kts`, with a reason, the exact module and an expiry date no
  more than six months ahead. CRITICAL findings can never be ignored; a HIGH finding is ignored only with
  the approval of a maintainer, recorded with its date in the reason.

## Public API

The `api/*.api` dumps are the contract. `kreateApiCheck` fails on every unrecorded change and `kreateApiSemverCheck`
on a version that does not match it. A deliberate change is recorded with `./gradlew kreateApiDump` and gets a
`CHANGELOG.md` entry. A breaking change needs a major version and a commit marked as breaking. Deprecate before
removing: `@Deprecated` with a `ReplaceWith`, for at least one minor release.

## Releases

The version lives in `gradle.properties` and nowhere else. Every build without a release tag is a `-SNAPSHOT`. A
release is a tag without a `v`, such as `1.0.0`, that equals that version and sits on a commit of `main`. Snapshots go
to `https://repo.davils.com/snapshots`, releases to `https://repo.davils.com/releases`, and never to Maven Central.

## Git

Conventional Commits in English with the module as scope, such as `feat(core): ...`, `fix(migration): ...` or
`test(fixture): ...`. Small commits, one concern each. Commit only when asked. Commits are signed. No
`Co-Authored-By` trailer and no other attribution to tools or AI assistants.
