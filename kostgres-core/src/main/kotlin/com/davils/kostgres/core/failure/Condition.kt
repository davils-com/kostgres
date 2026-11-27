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

package com.davils.kostgres.core.failure

/**
 * A condition of PostgreSQL that callers are likely to handle, identified by its SQLSTATE.
 *
 * A state that is not listed here is [Unknown], and its [SqlClass] decides how it is classified.
 *
 * @property state the five characters of the SQLSTATE, empty for [Unknown].
 * @property classification what a failure in this condition says about trying again.
 * @since 1.0.0
 */
public enum class Condition(public val state: String, public val classification: FailureClass) {
    /**
     * The server does not support a feature the statement uses.
     *
     * @since 1.0.0
     */
    FeatureNotSupported("0A000", SqlClass.of("0A").classification),

    /**
     * A subquery returned more rows than its context allows.
     *
     * @since 1.0.0
     */
    CardinalityViolation("21000", SqlClass.of("21").classification),

    /**
     * A text is longer than its column allows.
     *
     * @since 1.0.0
     */
    StringDataRightTruncation("22001", SqlClass.of("22").classification),

    /**
     * A number is out of the range of its type.
     *
     * @since 1.0.0
     */
    NumericValueOutOfRange("22003", SqlClass.of("22").classification),

    /**
     * A date or time is in an invalid format.
     *
     * @since 1.0.0
     */
    InvalidDatetimeFormat("22007", SqlClass.of("22").classification),

    /**
     * A date or time is out of range.
     *
     * @since 1.0.0
     */
    DatetimeFieldOverflow("22008", SqlClass.of("22").classification),

    /**
     * A division by zero.
     *
     * @since 1.0.0
     */
    DivisionByZero("22012", SqlClass.of("22").classification),

    /**
     * A parameter has an invalid value.
     *
     * @since 1.0.0
     */
    InvalidParameterValue("22023", SqlClass.of("22").classification),

    /**
     * A text does not represent a value of its type.
     *
     * @since 1.0.0
     */
    InvalidTextRepresentation("22P02", SqlClass.of("22").classification),

    /**
     * A character cannot be represented in the encoding of the database.
     *
     * @since 1.0.0
     */
    UntranslatableCharacter("22P05", SqlClass.of("22").classification),

    /**
     * An integrity constraint was violated.
     *
     * @since 1.0.0
     */
    IntegrityConstraintViolation("23000", SqlClass.of("23").classification),

    /**
     * A restricting foreign key was violated.
     *
     * @since 1.0.0
     */
    RestrictViolation("23001", SqlClass.of("23").classification),

    /**
     * A column that may not be null received null.
     *
     * @since 1.0.0
     */
    NotNullViolation("23502", SqlClass.of("23").classification),

    /**
     * A foreign key was violated.
     *
     * @since 1.0.0
     */
    ForeignKeyViolation("23503", SqlClass.of("23").classification),

    /**
     * A unique constraint was violated.
     *
     * @since 1.0.0
     */
    UniqueViolation("23505", SqlClass.of("23").classification),

    /**
     * A check constraint was violated.
     *
     * @since 1.0.0
     */
    CheckViolation("23514", SqlClass.of("23").classification),

    /**
     * An exclusion constraint was violated.
     *
     * @since 1.0.0
     */
    ExclusionViolation("23P01", SqlClass.of("23").classification),

    /**
     * A cursor was used in an invalid state.
     *
     * @since 1.0.0
     */
    InvalidCursorState("24000", SqlClass.of("24").classification),

    /**
     * A transaction was already running.
     *
     * @since 1.0.0
     */
    ActiveSqlTransaction("25001", SqlClass.of("25").classification),

    /**
     * A write ran in a transaction that may only read; on a former primary that was demoted, the same write
     * succeeds on the new primary.
     *
     * @since 1.0.0
     */
    ReadOnlyTransaction("25006", FailureClass.Transient),

    /**
     * No transaction was running.
     *
     * @since 1.0.0
     */
    NoActiveSqlTransaction("25P01", SqlClass.of("25").classification),

    /**
     * A statement ran in a transaction that had already failed.
     *
     * @since 1.0.0
     */
    InFailedTransaction("25P02", SqlClass.of("25").classification),

    /**
     * The transaction stayed idle longer than its idle timeout.
     *
     * @since 1.0.0
     */
    IdleInTransactionSessionTimeout("25P03", SqlClass.of("25").classification),

    /**
     * The transaction ran longer than its transaction timeout.
     *
     * @since 1.0.0
     */
    TransactionTimeout("25P04", SqlClass.of("25").classification),

    /**
     * The role may not log in.
     *
     * @since 1.0.0
     */
    InvalidAuthorization("28000", SqlClass.of("28").classification),

    /**
     * The password was refused.
     *
     * @since 1.0.0
     */
    InvalidPassword("28P01", SqlClass.of("28").classification),

    /**
     * An object cannot be dropped, because others depend on it.
     *
     * @since 1.0.0
     */
    DependentObjectsStillExist("2BP01", SqlClass.of("2B").classification),

    /**
     * A savepoint does not exist.
     *
     * @since 1.0.0
     */
    InvalidSavepointSpecification("3B001", SqlClass.of("3B").classification),

    /**
     * The database does not exist.
     *
     * @since 1.0.0
     */
    InvalidCatalogName("3D000", SqlClass.of("3D").classification),

    /**
     * The schema does not exist.
     *
     * @since 1.0.0
     */
    InvalidSchemaName("3F000", SqlClass.of("3F").classification),

    /**
     * The server rolled the transaction back.
     *
     * @since 1.0.0
     */
    TransactionRollback("40000", SqlClass.of("40").classification),

    /**
     * The transaction could not be serialized with others.
     *
     * @since 1.0.0
     */
    SerializationFailure("40001", SqlClass.of("40").classification),

    /**
     * A deferred constraint was violated at the commit.
     *
     * @since 1.0.0
     */
    TransactionIntegrityConstraintViolation("40002", FailureClass.Permanent),

    /**
     * It is unknown whether the statement completed.
     *
     * @since 1.0.0
     */
    StatementCompletionUnknown("40003", FailureClass.Uncertain),

    /**
     * The transaction was part of a deadlock.
     *
     * @since 1.0.0
     */
    DeadlockDetected("40P01", SqlClass.of("40").classification),

    /**
     * The role lacks a privilege.
     *
     * @since 1.0.0
     */
    InsufficientPrivilege("42501", SqlClass.of("42").classification),

    /**
     * The statement has a syntax error.
     *
     * @since 1.0.0
     */
    SyntaxError("42601", SqlClass.of("42").classification),

    /**
     * A name is invalid.
     *
     * @since 1.0.0
     */
    InvalidName("42602", SqlClass.of("42").classification),

    /**
     * A name is longer than the server allows.
     *
     * @since 1.0.0
     */
    NameTooLong("42622", SqlClass.of("42").classification),

    /**
     * A column does not exist.
     *
     * @since 1.0.0
     */
    UndefinedColumn("42703", SqlClass.of("42").classification),

    /**
     * An object does not exist.
     *
     * @since 1.0.0
     */
    UndefinedObject("42704", SqlClass.of("42").classification),

    /**
     * An object already exists.
     *
     * @since 1.0.0
     */
    DuplicateObject("42710", SqlClass.of("42").classification),

    /**
     * A function already exists.
     *
     * @since 1.0.0
     */
    DuplicateFunction("42723", SqlClass.of("42").classification),

    /**
     * A function does not exist.
     *
     * @since 1.0.0
     */
    UndefinedFunction("42883", SqlClass.of("42").classification),

    /**
     * A table does not exist.
     *
     * @since 1.0.0
     */
    UndefinedTable("42P01", SqlClass.of("42").classification),

    /**
     * A schema already exists.
     *
     * @since 1.0.0
     */
    DuplicateSchema("42P06", SqlClass.of("42").classification),

    /**
     * A table already exists.
     *
     * @since 1.0.0
     */
    DuplicateTable("42P07", SqlClass.of("42").classification),

    /**
     * The disk of the server is full.
     *
     * @since 1.0.0
     */
    DiskFull("53100", SqlClass.of("53").classification),

    /**
     * The server ran out of memory.
     *
     * @since 1.0.0
     */
    OutOfMemory("53200", SqlClass.of("53").classification),

    /**
     * The server admits no further connection.
     *
     * @since 1.0.0
     */
    TooManyConnections("53300", SqlClass.of("53").classification),

    /**
     * A limit of the configuration of the server was exceeded.
     *
     * @since 1.0.0
     */
    ConfigurationLimitExceeded("53400", SqlClass.of("53").classification),

    /**
     * A limit of the server was exceeded.
     *
     * @since 1.0.0
     */
    ProgramLimitExceeded("54000", SqlClass.of("54").classification),

    /**
     * The statement is too complex for the server.
     *
     * @since 1.0.0
     */
    StatementTooComplex("54001", SqlClass.of("54").classification),

    /**
     * An object is not in the state the statement needs.
     *
     * @since 1.0.0
     */
    ObjectNotInPrerequisiteState("55000", SqlClass.of("55").classification),

    /**
     * An object is in use by another session.
     *
     * @since 1.0.0
     */
    ObjectInUse("55006", FailureClass.Transient),

    /**
     * A lock was not granted, because another session holds it.
     *
     * @since 1.0.0
     */
    LockNotAvailable("55P03", FailureClass.Transient),

    /**
     * A statement was cancelled.
     *
     * @since 1.0.0
     */
    QueryCanceled("57014", FailureClass.Permanent),

    /**
     * The server is shutting down on request.
     *
     * @since 1.0.0
     */
    AdminShutdown("57P01", SqlClass.of("57").classification),

    /**
     * The server is shutting down after a crash of another session.
     *
     * @since 1.0.0
     */
    CrashShutdown("57P02", SqlClass.of("57").classification),

    /**
     * The server does not accept connections yet.
     *
     * @since 1.0.0
     */
    CannotConnectNow("57P03", SqlClass.of("57").classification),

    /**
     * The database was dropped.
     *
     * @since 1.0.0
     */
    DatabaseDropped("57P04", FailureClass.Permanent),

    /**
     * The session stayed idle longer than the idle session timeout of the server.
     *
     * @since 1.0.0
     */
    IdleSessionTimeout("57P05", SqlClass.of("57").classification),

    /**
     * A system error outside PostgreSQL.
     *
     * @since 1.0.0
     */
    SystemError("58000", SqlClass.of("58").classification),

    /**
     * An I/O error of the server.
     *
     * @since 1.0.0
     */
    IoError("58030", SqlClass.of("58").classification),

    /**
     * The snapshot of the transaction is too old.
     *
     * @since 1.0.0
     */
    SnapshotTooOld("72000", SqlClass.of("72").classification),

    /**
     * A PL/pgSQL function raised an exception.
     *
     * @since 1.0.0
     */
    RaiseException("P0001", SqlClass.of("P0").classification),

    /**
     * An internal error of the server.
     *
     * @since 1.0.0
     */
    InternalError("XX000", SqlClass.of("XX").classification),

    /**
     * The server found corrupted data.
     *
     * @since 1.0.0
     */
    DataCorrupted("XX001", SqlClass.of("XX").classification),

    /**
     * A state this version of Kostgres does not list; its [SqlClass] decides its classification.
     *
     * @since 1.0.0
     */
    Unknown("", FailureClass.Permanent),
    ;

    /**
     * The conditions by their state.
     *
     * @since 1.0.0
     */
    public companion object {
        private val byState: Map<String, Condition> = entries.associateBy { condition -> condition.state }

        /**
         * The condition of [state], or [Unknown] when it is not listed.
         *
         * @param state the five characters of an SQLSTATE.
         * @return the condition.
         * @since 1.0.0
         */
        public fun of(state: String): Condition = byState[state] ?: Unknown
    }
}
