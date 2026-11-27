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
 * The class of an SQLSTATE, its first two characters, as PostgreSQL lists them in Appendix A of its documentation.
 *
 * @property code the two characters of the class, empty for [Unknown].
 * @property classification what a failure of this class says about trying again, unless its [Condition] says
 *   otherwise.
 * @since 1.0.0
 */
public enum class SqlClass(public val code: String, public val classification: FailureClass) {
    /**
     * Successful completion.
     *
     * @since 1.0.0
     */
    SuccessfulCompletion("00", FailureClass.Permanent),

    /**
     * A warning.
     *
     * @since 1.0.0
     */
    Warning("01", FailureClass.Permanent),

    /**
     * No data.
     *
     * @since 1.0.0
     */
    NoData("02", FailureClass.Permanent),

    /**
     * An SQL statement that is not yet complete.
     *
     * @since 1.0.0
     */
    StatementNotComplete("03", FailureClass.Permanent),

    /**
     * A connection exception: the connection failed or was lost.
     *
     * @since 1.0.0
     */
    ConnectionException("08", FailureClass.Transient),

    /**
     * An exception of a triggered action.
     *
     * @since 1.0.0
     */
    TriggeredActionException("09", FailureClass.Permanent),

    /**
     * A feature the server does not support.
     *
     * @since 1.0.0
     */
    FeatureNotSupported("0A", FailureClass.Permanent),

    /**
     * An invalid transaction initiation.
     *
     * @since 1.0.0
     */
    InvalidTransactionInitiation("0B", FailureClass.Permanent),

    /**
     * A locator exception.
     *
     * @since 1.0.0
     */
    LocatorException("0F", FailureClass.Permanent),

    /**
     * An invalid grantor.
     *
     * @since 1.0.0
     */
    InvalidGrantor("0L", FailureClass.Permanent),

    /**
     * An invalid role specification.
     *
     * @since 1.0.0
     */
    InvalidRoleSpecification("0P", FailureClass.Permanent),

    /**
     * A diagnostics exception.
     *
     * @since 1.0.0
     */
    DiagnosticsException("0Z", FailureClass.Permanent),

    /**
     * A case not found.
     *
     * @since 1.0.0
     */
    CaseNotFound("20", FailureClass.Permanent),

    /**
     * A cardinality violation.
     *
     * @since 1.0.0
     */
    CardinalityViolation("21", FailureClass.Permanent),

    /**
     * A data exception, such as a value out of range or in the wrong format.
     *
     * @since 1.0.0
     */
    DataException("22", FailureClass.Permanent),

    /**
     * An integrity constraint violation.
     *
     * @since 1.0.0
     */
    IntegrityConstraintViolation("23", FailureClass.Permanent),

    /**
     * An invalid cursor state.
     *
     * @since 1.0.0
     */
    InvalidCursorState("24", FailureClass.Permanent),

    /**
     * An invalid transaction state.
     *
     * @since 1.0.0
     */
    InvalidTransactionState("25", FailureClass.Permanent),

    /**
     * An invalid SQL statement name.
     *
     * @since 1.0.0
     */
    InvalidStatementName("26", FailureClass.Permanent),

    /**
     * A triggered data change violation.
     *
     * @since 1.0.0
     */
    TriggeredDataChangeViolation("27", FailureClass.Permanent),

    /**
     * An invalid authorization specification.
     *
     * @since 1.0.0
     */
    InvalidAuthorization("28", FailureClass.Permanent),

    /**
     * Dependent privilege descriptors that still exist.
     *
     * @since 1.0.0
     */
    DependentPrivilegeDescriptors("2B", FailureClass.Permanent),

    /**
     * An invalid transaction termination.
     *
     * @since 1.0.0
     */
    InvalidTransactionTermination("2D", FailureClass.Permanent),

    /**
     * An exception of an SQL routine.
     *
     * @since 1.0.0
     */
    RoutineException("2F", FailureClass.Permanent),

    /**
     * An invalid cursor name.
     *
     * @since 1.0.0
     */
    InvalidCursorName("34", FailureClass.Permanent),

    /**
     * An exception of an external routine.
     *
     * @since 1.0.0
     */
    ExternalRoutineException("38", FailureClass.Permanent),

    /**
     * An exception of the invocation of an external routine.
     *
     * @since 1.0.0
     */
    ExternalRoutineInvocation("39", FailureClass.Permanent),

    /**
     * A savepoint exception.
     *
     * @since 1.0.0
     */
    SavepointException("3B", FailureClass.Permanent),

    /**
     * An invalid catalog name: the database does not exist.
     *
     * @since 1.0.0
     */
    InvalidCatalogName("3D", FailureClass.Permanent),

    /**
     * An invalid schema name.
     *
     * @since 1.0.0
     */
    InvalidSchemaName("3F", FailureClass.Permanent),

    /**
     * A transaction rollback, such as a serialization failure or a deadlock.
     *
     * @since 1.0.0
     */
    TransactionRollback("40", FailureClass.Transient),

    /**
     * A syntax error or an access rule violation.
     *
     * @since 1.0.0
     */
    SyntaxOrAccessRule("42", FailureClass.Permanent),

    /**
     * A violation of a `WITH CHECK OPTION`.
     *
     * @since 1.0.0
     */
    CheckOptionViolation("44", FailureClass.Permanent),

    /**
     * Insufficient resources, such as a full disk or too many connections.
     *
     * @since 1.0.0
     */
    InsufficientResources("53", FailureClass.Transient),

    /**
     * A program limit exceeded.
     *
     * @since 1.0.0
     */
    ProgramLimitExceeded("54", FailureClass.Permanent),

    /**
     * An object not in its prerequisite state.
     *
     * @since 1.0.0
     */
    ObjectNotInPrerequisiteState("55", FailureClass.Permanent),

    /**
     * An operator intervention, such as a shutdown or a cancellation.
     *
     * @since 1.0.0
     */
    OperatorIntervention("57", FailureClass.Transient),

    /**
     * A system error outside PostgreSQL, such as an I/O error.
     *
     * @since 1.0.0
     */
    SystemError("58", FailureClass.Transient),

    /**
     * A snapshot failure.
     *
     * @since 1.0.0
     */
    SnapshotFailure("72", FailureClass.Permanent),

    /**
     * An error in the configuration file of the server.
     *
     * @since 1.0.0
     */
    ConfigurationFileError("F0", FailureClass.Permanent),

    /**
     * An error of a foreign data wrapper.
     *
     * @since 1.0.0
     */
    ForeignDataWrapperError("HV", FailureClass.Permanent),

    /**
     * An error raised in PL/pgSQL.
     *
     * @since 1.0.0
     */
    PlpgsqlError("P0", FailureClass.Permanent),

    /**
     * An internal error of the server.
     *
     * @since 1.0.0
     */
    InternalError("XX", FailureClass.Permanent),

    /**
     * A class this version of Kostgres does not know; it is treated as permanent.
     *
     * @since 1.0.0
     */
    Unknown("", FailureClass.Permanent),
    ;

    /**
     * The classes by their code.
     *
     * @since 1.0.0
     */
    public companion object {
        private val byCode: Map<String, SqlClass> = entries.associateBy { sqlClass -> sqlClass.code }

        /**
         * The class of [code], or [Unknown] when this version of Kostgres does not know it.
         *
         * @param code the first two characters of an SQLSTATE.
         * @return the class.
         * @since 1.0.0
         */
        public fun of(code: String): SqlClass = byCode[code] ?: Unknown
    }
}
