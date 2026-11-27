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

package com.davils.kostgres.migration

/**
 * How an applied migration differs from the source.
 *
 * @since 1.0.0
 */
public enum class DriftKind {
    /**
     * The script of the migration changed after it was applied.
     *
     * @since 1.0.0
     */
    Checksum,

    /**
     * The description of the migration changed after it was applied.
     *
     * @since 1.0.0
     */
    Description,

    /**
     * The kind of the migration changed after it was applied.
     *
     * @since 1.0.0
     */
    Type,

    /**
     * A migration was applied that the source no longer holds.
     *
     * @since 1.0.0
     */
    Missing,

    /**
     * A migration failed when it was applied and left the schema in between.
     *
     * @since 1.0.0
     */
    Failed,

    /**
     * Flyway reported another difference.
     *
     * @since 1.0.0
     */
    Other,
}
