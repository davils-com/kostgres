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

package com.davils.kostgres.migration.internal

import org.flywaydb.core.api.logging.Log

internal class SilentLog : Log {
    override fun debug(message: String?) = Unit

    override fun info(message: String?) = Unit

    override fun warn(message: String?) = Unit

    override fun error(message: String?) = Unit

    override fun error(message: String?, exception: Exception?) = Unit

    override fun notice(message: String?) = Unit
}
