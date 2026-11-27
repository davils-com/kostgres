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

package com.davils.kostgres.outbox.internal

import com.davils.kostgres.core.name.Identifier

internal const val MAX_ERROR_LENGTH: Int = 500

private const val TERMINATOR: String = ";\n"

internal fun schemaOf(schema: Identifier, grantee: Identifier?): String {
    val name = schema.quoted
    val grants = grantee?.let { role -> grantsOf(schema = name, role = role.quoted) }.orEmpty()
    val statements = tablesOf(name) + grants
    return statements.joinToString(separator = TERMINATOR, postfix = TERMINATOR)
}

private fun tablesOf(schema: String): List<String> = listOf(
    "create table $schema.outbox_message (" +
        "position bigint generated always as identity primary key, " +
        "id uuid not null default uuidv7() unique, " +
        "topic text not null check (char_length(topic) between 1 and $MAX_TEXT_LENGTH and topic !~ $CONTROLS), " +
        "key text not null check (char_length(key) between 1 and $MAX_TEXT_LENGTH and key !~ $CONTROLS), " +
        "payload bytea not null check (octet_length(payload) <= $MAX_PAYLOAD_BYTES), " +
        "created_at timestamptz not null default now(), " +
        "available_at timestamptz not null default now(), " +
        "attempts integer not null default 0, " +
        "lease uuid, " +
        "lease_until timestamptz" +
        ") with (autovacuum_vacuum_scale_factor = 0.01, autovacuum_analyze_scale_factor = 0.01)",
    "create index outbox_message_order on $schema.outbox_message (topic, key, position)",
    "create index outbox_message_due on $schema.outbox_message (available_at, position)",
    "create table $schema.outbox_dead_letter (" +
        "id uuid primary key, " +
        "topic text not null check (char_length(topic) between 1 and $MAX_TEXT_LENGTH and topic !~ $CONTROLS), " +
        "key text not null check (char_length(key) between 1 and $MAX_TEXT_LENGTH and key !~ $CONTROLS), " +
        "payload bytea not null check (octet_length(payload) <= $MAX_PAYLOAD_BYTES), " +
        "created_at timestamptz not null, " +
        "attempts integer not null, " +
        "failed_at timestamptz not null default now(), " +
        "error text not null check (char_length(error) <= $MAX_ERROR_LENGTH)" +
        ")",
    "create index outbox_dead_letter_failed on $schema.outbox_dead_letter (failed_at, id)",
    "create table $schema.inbox_message (" +
        "consumer text not null check " +
        "(char_length(consumer) between 1 and $MAX_TEXT_LENGTH and consumer !~ $CONTROLS), " +
        "id uuid not null, " +
        "processed_at timestamptz not null default now(), " +
        "primary key (consumer, id)" +
        ")",
    "create index inbox_message_processed on $schema.inbox_message (processed_at)",
)

private fun grantsOf(schema: String, role: String): List<String> = listOf(
    "grant usage on schema $schema to $role",
    "grant select, insert, update, delete on $schema.outbox_message, $schema.outbox_dead_letter, " +
        "$schema.inbox_message to $role",
)
