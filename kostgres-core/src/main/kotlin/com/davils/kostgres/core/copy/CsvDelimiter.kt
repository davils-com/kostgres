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

package com.davils.kostgres.core.copy

/**
 * What separates the columns of comma separated values.
 *
 * @property literal the delimiter as a literal of SQL.
 * @since 1.0.0
 */
public enum class CsvDelimiter(internal val literal: String) {
    /**
     * A comma, the default.
     *
     * @since 1.0.0
     */
    Comma("','"),

    /**
     * A semicolon.
     *
     * @since 1.0.0
     */
    Semicolon("';'"),

    /**
     * A vertical bar.
     *
     * @since 1.0.0
     */
    Pipe("'|'"),

    /**
     * A tab.
     *
     * @since 1.0.0
     */
    Tab("E'\\t'"),
}
