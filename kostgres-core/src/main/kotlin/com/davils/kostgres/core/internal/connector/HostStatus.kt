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

package com.davils.kostgres.core.internal.connector

import org.postgresql.util.HostSpec
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class HostStatus(private val recheck: Duration, private val timeSource: TimeSource.WithComparableMarks) {
    private val skipped: ConcurrentHashMap<String, ComparableTimeMark> = ConcurrentHashMap()

    fun ordered(hosts: List<HostSpec>): List<HostSpec> {
        val (avoided, preferred) = hosts.partition(::isAvoided)
        return preferred + avoided
    }

    fun succeeded(host: HostSpec) {
        skipped.remove(keyOf(host))
    }

    fun failed(host: HostSpec) {
        skipped[keyOf(host)] = timeSource.markNow()
    }

    private fun isAvoided(host: HostSpec): Boolean {
        val since = skipped[keyOf(host)] ?: return false
        return since.elapsedNow() < recheck
    }

    private fun keyOf(host: HostSpec): String = "${host.host}:${host.port}"
}
