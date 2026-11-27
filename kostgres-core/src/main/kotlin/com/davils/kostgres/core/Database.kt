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

@file:OptIn(DavilsInternal::class)

package com.davils.kostgres.core

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.environment
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.failure.contained
import com.davils.kore.core.failure.rethrowIfFatal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kore.core.validation.Validatable
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.Phase
import com.davils.kostgres.core.failure.UnsupportedReason
import com.davils.kostgres.core.internal.connector.ConnectObserver
import com.davils.kostgres.core.internal.credentials.CredentialsCache
import com.davils.kostgres.core.internal.driver.FailureClassifier
import com.davils.kostgres.core.internal.driver.JdbcFailures
import com.davils.kostgres.core.internal.lock.Election
import com.davils.kostgres.core.internal.lock.SessionLocks
import com.davils.kostgres.core.internal.node.HealthJudge
import com.davils.kostgres.core.internal.node.Node
import com.davils.kostgres.core.internal.node.NodeNames
import com.davils.kostgres.core.internal.node.NodeQueries
import com.davils.kostgres.core.internal.node.NodeStatus
import com.davils.kostgres.core.internal.node.ReplicaMonitor
import com.davils.kostgres.core.internal.node.Router
import com.davils.kostgres.core.internal.pool.ConnectionPool
import com.davils.kostgres.core.internal.pool.PoolApi
import com.davils.kostgres.core.internal.pool.PoolScheduler
import com.davils.kostgres.core.internal.resilience.Guard
import com.davils.kostgres.core.internal.telemetry.ConnectionReporter
import com.davils.kostgres.core.internal.telemetry.Telemetry
import com.davils.kostgres.core.internal.tenancy.Tenancy
import com.davils.kostgres.core.internal.transaction.CancelEscalation
import com.davils.kostgres.core.internal.transaction.TransactionRunner
import com.davils.kostgres.core.internal.wiring.DatabaseSeams
import com.davils.kostgres.core.lock.ElectionOptions
import com.davils.kostgres.core.lock.ElectionOptionsBuilder
import com.davils.kostgres.core.lock.Leadership
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.lock.SessionLockOptionsBuilder
import com.davils.kostgres.core.transaction.Commit
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.core.transaction.TransactionOptions
import com.davils.kostgres.core.transaction.TransactionOptionsBuilder
import com.davils.krypt.keystore.Identity
import com.davils.krypt.x509.path.TrustAnchor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.sql.Connection
import java.sql.SQLException
import kotlin.time.Duration

/**
 * A PostgreSQL database: a primary, its replicas and their pools, built by [postgres].
 *
 * A database is safe for concurrent use and lives as long as the application; it is closed once, at shutdown. Every
 * call that reaches the server returns an `Outcome` with a [DatabaseFailure]; exceptions are left to programming
 * errors and to the code a caller hands in. A database is also a health indicator of kollect: it is down while
 * closed or while its primary cannot be reached, degraded while its circuit breaker is open or a replica serves no
 * reads, and never degrades while it is idle.
 *
 * @since 1.0.0
 */
public class Database internal constructor(
    /**
     * The description the database was built from.
     *
     * @since 1.0.0
     */
    public val configuration: DatabaseConfiguration,
    parent: CoroutineScope,
    /**
     * The dispatcher every blocking call of the driver runs on, for the modules of Kostgres that drive a connection
     * themselves.
     *
     * @since 1.0.0
     */
    @property:DavilsInternal public val dispatcher: CoroutineDispatcher,
    seamsOf: (CredentialsCache, PoolScheduler, ConnectObserver) -> DatabaseSeams,
) : Transactions,
    HealthIndicator,
    AutoCloseable {
    private val mutableState = MutableStateFlow(DatabaseState.Created)
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private val telemetry = Telemetry(
        database = configuration.name,
        configuration = configuration.telemetry,
        server = configuration.endpoint.addresses
            .first()
            .toString(),
    )
    private val classifier = FailureClassifier(
        isDiagnosticsEnabled = configuration.telemetry.isDiagnosticsEnabled,
        socketTimeout = configuration.connection.socketTimeout,
    )
    private val credentials = CredentialsCache(
        provider = configuration.credentials,
        refreshAhead = configuration.credentialsRefresh,
        clock = configuration.telemetry.clock,
        onRotated = ::rotated,
    )
    private val scheduler = PoolScheduler(scope, dispatcher, configuration.telemetry.timeSource)
    private val seams: DatabaseSeams = seamsOf(credentials, scheduler, ConnectionReporter(telemetry, classifier))
    private val primary = Node(
        name = NodeNames.PRIMARY,
        pool = poolOf(seams.primary),
        isPrimary = true,
        initial = NodeStatus(),
    )
    private val replicas: List<Node> = seams.replicas.mapIndexed { index, api ->
        Node(
            name = NodeNames.replica(index),
            pool = poolOf(api),
            isPrimary = false,
            initial = NodeStatus(isReachable = false),
        )
    }
    private val router = Router(
        primary = primary,
        replicas = replicas,
        configuration = configuration.replicas,
        telemetry = telemetry,
    )
    private val resilience = resilienceEnvironment()
    private val guard = Guard(configuration.resilience, configuration.name, resilience)
    private val queries = NodeQueries(dispatcher, classifier)
    private val health = HealthJudge(
        primary = primary,
        replicas = replicas,
        router = router,
        breaker = guard.breaker,
        tls = configuration.tls.context?.takeIf { configuration.tls.isEnabled },
        clock = configuration.telemetry.clock,
    )
    private val locks = SessionLocks(
        primary = primary,
        dispatcher = dispatcher,
        classifier = classifier,
        timeSource = configuration.telemetry.timeSource,
    )
    private val runner = TransactionRunner(
        router = router,
        tenancy = Tenancy(configuration.tenancy),
        dispatcher = dispatcher,
        escalation = CancelEscalation(scope, dispatcher, configuration.connection.cancelTimeout),
        classifier = classifier,
        guard = guard,
        telemetry = telemetry,
        applicationName = configuration.applicationName,
        fetchSize = configuration.connection.fetchSize,
        timeSource = configuration.telemetry.timeSource,
    )

    /**
     * Where the database is in its life.
     *
     * @since 1.0.0
     */
    public val state: StateFlow<DatabaseState> = mutableState.asStateFlow()

    init {
        scope.launch { credentials.renewing() }
        telemetry.pools { (listOf(primary) + replicas).associate { node -> node.name to node.pool.gauges() } }
        telemetry.lags(
            lags = { replicas.associate { node -> node.name to node.status.value.lag } },
            delays = { replicas.associate { node -> node.name to node.status.value.delay } },
        )
        val monitor = ReplicaMonitor(
            router = router,
            queries = queries,
            telemetry = telemetry,
            interval = configuration.replicas.checkInterval,
        )
        scope.launch { monitor.run() }
    }

    /**
     * Reaches the primary and checks it: its version, its encoding, whether it takes writes and, with tenancy, the
     * rights of the role. Call it once at startup to fail fast; every new connection is checked the same way
     * regardless.
     *
     * @return what the database learned about the primary, or why it cannot use it.
     * @since 1.0.0
     */
    public suspend fun connect(): Outcome<ServerInfo, DatabaseFailure> {
        if (mutableState.value == DatabaseState.Closed) return Outcome.Failure(DatabaseFailure.Closed)
        val reached = queries.ask(primary) { connection -> connection.isValid(VALIDATION_SECONDS) }
        return when (reached) {
            is Outcome.Success -> reachedServer()
            is Outcome.Failure -> unreachable(reached.failure)
        }
    }

    private fun reachedServer(): Outcome<ServerInfo, DatabaseFailure> {
        val version = seams.handshake.facts?.version ?: UNKNOWN_VERSION
        mutableState.compareAndSet(expect = DatabaseState.Created, update = DatabaseState.Ready)
        return Outcome.Success(ServerInfo(version))
    }

    private fun unreachable(failure: DatabaseFailure): Outcome<ServerInfo, DatabaseFailure> = Outcome.Failure(failure)

    /**
     * Rotates the identities, the trust anchors or both of the TLS context of the database and replaces every pooled
     * connection as it is returned, so new connections hand over the new client certificate and trust only the new
     * anchors at once. A connection that is in use finishes its work first.
     *
     * @param identities the new client identities, or `null` to keep them.
     * @param anchors the new trust anchors, or `null` to keep them.
     * @return nothing; `Unsupported` for a database without TLS; `Closed` after [close].
     * @throws IllegalArgumentException if a limit of the TLS configuration of krypt is exceeded.
     * @throws IllegalStateException if the key of an identity was destroyed.
     * @since 1.0.0
     */
    public suspend fun rotateTls(
        identities: List<Identity>? = null,
        anchors: List<TrustAnchor>? = null,
    ): Outcome<Unit, DatabaseFailure> {
        val refusal = rotationRefusal()
        if (refusal != null) return Outcome.Failure(refusal)
        val context = checkNotNull(configuration.tls.context)
        context.rotate(identities = identities, anchors = anchors)
        primary.pool.retire()
        replicas.forEach { replica -> replica.pool.retire() }
        telemetry.tlsRotated()
        return Outcome.Success(Unit)
    }

    override suspend fun <T> transaction(
        options: TransactionOptionsBuilder.() -> Unit,
        block: suspend Transaction.() -> T,
    ): Outcome<T, DatabaseFailure> = committed(isReadOnly = false, options = options, block = block).map { it.value }

    override suspend fun <T> read(
        options: TransactionOptionsBuilder.() -> Unit,
        block: suspend Transaction.() -> T,
    ): Outcome<T, DatabaseFailure> = committed(isReadOnly = true, options = options, block = block).map { it.value }

    /**
     * Runs [block] in a transaction that may write, as [transaction] does, and returns where the primary stood after
     * the commit when the options track the position, so a later read can wait for it on a replica.
     *
     * @param T the type of the result.
     * @param options tunes the transaction.
     * @param block the work.
     * @return the value of [block] with the position, or why the transaction failed.
     * @throws Throwable whatever [block] throws other than a failure of the database, after the rollback.
     * @since 1.0.0
     */
    public suspend fun <T> committed(
        options: TransactionOptionsBuilder.() -> Unit = {},
        block: suspend Transaction.() -> T,
    ): Outcome<Commit<T>, DatabaseFailure> = committed(isReadOnly = false, options = options, block = block)

    /**
     * Holds the session lock of [key] while [block] runs, on a connection of the primary that is kept for it. Unlike
     * a lock of a transaction, it spans as many transactions as [block] runs, such as the batches of a long job.
     *
     * The connection that holds the lock is checked every heartbeat while [block] runs. When a check finds it broken,
     * the lock is gone with it, so [block] is cancelled and the call fails with that failure of the connection.
     *
     * @param T the type of the result.
     * @param key the key.
     * @param options tunes the lock: its mode, how long to wait for it and the heartbeat.
     * @param block the work under the lock.
     * @return the value of [block]; `Invalid` for invalid options; a timeout of the kind `Lock` when another session
     *   held the lock longer than the wait; the failure of the connection when it broke while [block] ran;
     *   `Unsupported` behind a pooler in transaction mode; `Closed` after [close].
     * @throws Throwable whatever [block] throws, after the lock was released.
     * @since 1.0.0
     */
    public suspend fun <T> sessionLock(
        key: LockKey,
        options: SessionLockOptionsBuilder.() -> Unit = {},
        block: suspend () -> T,
    ): Outcome<T, DatabaseFailure> {
        val refusal = sessionRefusal()
        if (refusal != null) return Outcome.Failure(refusal)
        return when (val built = builtOf(SessionLockOptionsBuilder(), options)) {
            is Outcome.Success -> locks.locked(key, built.value, block)
            is Outcome.Failure -> built
        }
    }

    /**
     * Enters the election of [key] and competes for its leadership for as long as [scope] lives. Every process that
     * competes names the same key; the process that holds its session lock on a connection of the primary leads.
     *
     * A leader checks that connection every heartbeat and becomes a candidate again as soon as a check fails. A
     * candidate tries again after a backoff that grows with full jitter from the retry to the longest retry, and
     * starts over at the retry once it led. Cancelling [scope] or closing the database resigns: a leader releases
     * the lock, and the leadership ends as [Leadership.Resigned].
     *
     * @param key the key of the election, the same in every process that competes.
     * @param scope the scope the election runs in; it resigns when the scope ends.
     * @param options tunes the heartbeat and the backoff of the election.
     * @return where the process stands in the election, starting as [Leadership.Candidate]; `Invalid` for invalid
     *   options; `Unsupported` behind a pooler in transaction mode; `Closed` after [close].
     * @since 1.0.0
     */
    public fun leader(
        key: LockKey,
        scope: CoroutineScope,
        options: ElectionOptionsBuilder.() -> Unit = {},
    ): Outcome<StateFlow<Leadership>, DatabaseFailure> {
        val refusal = sessionRefusal()
        if (refusal != null) return Outcome.Failure(refusal)
        return builtOf(ElectionOptionsBuilder(), options).map { built -> elected(key, scope, built) }
    }

    /**
     * Opens a connection of its own on the primary through the sealed driver path, outside of every pool, for the
     * modules of Kostgres that hold a session for long, such as the listener of notifications or the migrator. The
     * connection passes the same handshake as every other one; the caller owns it and closes it.
     *
     * @param credentials the credentials to log in with, such as those of the owner of the schema, or `null` for the
     *   credentials of the database.
     * @return the connection; `Unsupported` behind a pooler in transaction mode, which keeps no session; `Closed`
     *   after [close]; or why the connection could not be opened.
     * @since 1.0.0
     */
    @DavilsInternal
    @Suppress("MissingUseCall")
    public suspend fun dedicated(credentials: Credentials? = null): Outcome<Connection, DatabaseFailure> {
        val refusal = sessionRefusal()
        if (refusal != null) return Outcome.Failure(refusal)
        val login = credentials ?: this.credentials.current()
        val connector = checkNotNull(seams.connector)
        val opened = withContext(NonCancellable + dispatcher) { contained { connector.connect(login) } }
        return opened.fold(onSuccess = { connection -> Outcome.Success(connection) }, onFailure = ::unopened)
    }

    /**
     * Classifies a failure of the driver as every call of the database does, for the modules of Kostgres that drive
     * a connection themselves.
     *
     * @param exception the failure of the driver.
     * @param phase where the failure happened.
     * @return the failure.
     * @since 1.0.0
     */
    @DavilsInternal
    public fun failureOf(exception: SQLException, phase: Phase): DatabaseFailure =
        classifier.classify(JdbcFailures.of(exception), phase)

    private fun unopened(failure: Throwable): Outcome<Connection, DatabaseFailure> {
        failure.rethrowIfFatal()
        if (failure !is SQLException) throw failure
        return Outcome.Failure(failureOf(failure, Phase.Connect))
    }

    /**
     * Waits until every connection of every pool was returned, such as during a graceful shutdown after the work
     * that uses the database was stopped.
     *
     * @param timeout how long to wait.
     * @return whether every connection was returned in time.
     * @since 1.0.0
     */
    public suspend fun drain(timeout: Duration): Boolean {
        val pools = (listOf(primary) + replicas).map { node -> node.pool.inUse }
        val idle = combine(pools) { counts -> counts.all { count -> count == 0 } }
        return withTimeoutOrNull(timeout) { idle.first { isIdle -> isIdle } } == true
    }

    /**
     * Closes the database: every call after it fails with `Closed`, its coroutines end and its pools close their
     * connections. Closing it again does nothing.
     *
     * @since 1.0.0
     */
    override fun close() {
        val previous = mutableState.getAndUpdate { DatabaseState.Closed }
        if (previous == DatabaseState.Closed) return
        scope.cancel()
        primary.pool.close()
        replicas.forEach { replica -> replica.pool.close() }
        scheduler.shutdownNow()
        telemetry.closed()
    }

    override suspend fun check(): Health = health.judged(isClosed = mutableState.value == DatabaseState.Closed)

    private fun rotationRefusal(): DatabaseFailure? {
        if (mutableState.value == DatabaseState.Closed) return DatabaseFailure.Closed
        val isTls = configuration.tls.isEnabled && configuration.tls.context != null
        return DatabaseFailure.Unsupported(UnsupportedReason.TlsDisabled).takeUnless { isTls }
    }

    override fun toString(): String = "Database(${configuration.name}, ${mutableState.value})"

    private suspend fun <T> committed(
        isReadOnly: Boolean,
        options: TransactionOptionsBuilder.() -> Unit,
        block: suspend Transaction.() -> T,
    ): Outcome<Commit<T>, DatabaseFailure> {
        if (mutableState.value == DatabaseState.Closed) return Outcome.Failure(DatabaseFailure.Closed)
        return when (val built = optionsOf(isReadOnly, options)) {
            is Outcome.Success -> runner.run(built.value, block)
            is Outcome.Failure -> built
        }
    }

    private fun optionsOf(
        isReadOnly: Boolean,
        configure: TransactionOptionsBuilder.() -> Unit,
    ): Outcome<TransactionOptions, DatabaseFailure> {
        val builder = TransactionOptionsBuilder(
            defaults = configuration.transactions,
            replicas = configuration.replicas,
            socketTimeout = configuration.connection.socketTimeout,
            isReadOnly = isReadOnly,
        )
        builder.configure()
        val report = builder.validate()
        if (!report.isValid) return Outcome.Failure(DatabaseFailure.Invalid(report))
        return Outcome.Success(builder.build())
    }

    private fun elected(key: LockKey, scope: CoroutineScope, options: ElectionOptions): StateFlow<Leadership> {
        val state = MutableStateFlow(Leadership.Candidate)
        val election = Election(
            key = key,
            locks = locks,
            telemetry = telemetry,
            options = options,
            entropy = resilience.entropy,
            state = state,
        )
        scope.launch { election.run() }
        return state.asStateFlow()
    }

    private fun <O : Validatable, B : ValidatingBuilder<O>> builtOf(
        builder: B,
        configure: B.() -> Unit,
    ): Outcome<O, DatabaseFailure> {
        builder.configure()
        val report = builder.validate()
        if (!report.isValid) return Outcome.Failure(DatabaseFailure.Invalid(report))
        return Outcome.Success(builder.build())
    }

    private fun sessionRefusal(): DatabaseFailure? {
        if (mutableState.value == DatabaseState.Closed) return DatabaseFailure.Closed
        val isPooled = configuration.profile == Profile.TransactionPooler
        return DatabaseFailure.Unsupported(UnsupportedReason.TransactionPooler).takeIf { isPooled }
    }

    private fun poolOf(api: PoolApi): ConnectionPool = ConnectionPool(
        configuration = configuration.pool,
        api = api,
        credentials = credentials,
        dispatcher = dispatcher,
        scope = scope,
        timeSource = configuration.telemetry.timeSource,
        classifier = classifier,
    )

    private fun rotated(isRefused: Boolean) {
        telemetry.rotated(isRefused)
        scope.launch {
            primary.pool.retire()
            replicas.forEach { replica -> replica.pool.retire() }
        }
    }

    private fun resilienceEnvironment(): Environment = environment {
        timeSource = configuration.telemetry.timeSource
        tracer = configuration.telemetry.tracer
        configuration.telemetry.meters?.let { registry -> meters(registry) }
        configuration.telemetry.events?.let { bus -> events(bus) }
        scope(scope)
    }

    private companion object {
        private const val UNKNOWN_VERSION: String = "unknown"
        private const val VALIDATION_SECONDS: Int = 5
    }
}
