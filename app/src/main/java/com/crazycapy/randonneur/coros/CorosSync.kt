/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.coros

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

object CorosSyncPolicy {
    const val SEARCH_DAYS = 14

    fun canAutoSync(connected: Boolean, status: CorosStatus): Boolean =
        connected && status == CorosStatus.CONNECTED

    fun buttonLabel(hasEnrichment: Boolean, sync: CorosRideSync?): String = when {
        sync?.syncing == true -> "Syncing…"
        hasEnrichment -> "Sync again"
        sync?.completedAtMs != null -> "Retry sync"
        else -> "Sync COROS"
    }

    fun noMatchMessage(rideStartSec: Long, rideEndSec: Long): String {
        val window = rideWindow(rideStartSec, rideEndSec)
        return "No COROS activity overlapped $window in the last $SEARCH_DAYS days. " +
            "Save/upload the ride on the watch, then Sync again."
    }

    fun keepExistingMessage(rideStartSec: Long, rideEndSec: Long): String {
        val window = rideWindow(rideStartSec, rideEndSec)
        return "No new COROS overlap for $window; keeping the existing match. " +
            "Save/upload on the watch, then Sync again."
    }

    fun lastAttemptLine(sync: CorosRideSync?, enrichmentSyncedAtMs: Long?): String? {
        val attempt = sync?.completedAtMs
            ?: sync?.attemptMs
            ?: enrichmentSyncedAtMs?.takeIf { it > 0L }
            ?: return null
        val prefix = if (sync?.syncing == true) "Previous attempt" else "Last attempt"
        return "$prefix ${formatTime(attempt)}"
    }

    private fun rideWindow(startSec: Long, endSec: Long): String {
        if (startSec <= 0L) return "this ride"
        val start = Instant.ofEpochSecond(startSec).atZone(ZoneId.systemDefault())
        val end = Instant.ofEpochSecond(endSec.coerceAtLeast(startSec)).atZone(ZoneId.systemDefault())
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        return "${formatter.format(start)}–${formatter.format(end)}"
    }

    private fun formatTime(ms: Long): String =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
}

data class CorosProvenance(
    val appRecorded: List<String>,
    val corosAdded: List<String>,
    val keptApp: List<String>,
)

object CorosProvenancePlanner {
    fun from(metrics: RideMetrics, enrichment: CorosEnrichment): CorosProvenance {
        val app = mutableListOf<String>()
        val coros = mutableListOf<String>()
        entries(metrics).forEach { (label, merged) ->
            val value = merged.value ?: return@forEach
            val line = "$label ${formatValue(value)}"
            when (merged.source) {
                MetricSource.APP -> app.add(line)
                MetricSource.COROS -> coros.add(line)
            }
        }
        val kept = mutableListOf<String>()
        if ((enrichment.avgHr != null || enrichment.maxHr != null) &&
            metrics.avgHr?.source == MetricSource.APP
        ) {
            kept.add("heart rate")
        }
        if ((enrichment.avgCadence != null || enrichment.maxCadence != null) &&
            metrics.avgCadence?.source == MetricSource.APP
        ) {
            kept.add("cadence")
        }
        if ((enrichment.avgPowerW != null || enrichment.maxPowerW != null) &&
            metrics.avgPowerW?.source == MetricSource.APP
        ) {
            kept.add("power")
        }
        if (enrichment.elevationGainM != null && metrics.elevationGainM?.source == MetricSource.APP) {
            kept.add("elevation")
        }
        if (enrichment.calories != null && metrics.calories?.source == MetricSource.APP) {
            kept.add("calories")
        }
        return CorosProvenance(app, coros, kept)
    }

    private fun entries(metrics: RideMetrics): List<Pair<String, MergedValue<*>>> = listOfNotNull(
        metrics.avgHr?.let { "avg HR" to it },
        metrics.maxHr?.let { "max HR" to it },
        metrics.avgCadence?.let { "avg cadence" to it },
        metrics.maxCadence?.let { "max cadence" to it },
        metrics.avgPowerW?.let { "avg power" to it },
        metrics.maxPowerW?.let { "max power" to it },
        metrics.trainingLoad?.let { "training load" to it },
        metrics.aerobicTrainingEffect?.let { "aerobic TE" to it },
        metrics.anaerobicTrainingEffect?.let { "anaerobic TE" to it },
        metrics.calories?.let { "calories" to it },
        metrics.elevationGainM?.let { "elevation gain" to it },
    )

    private fun formatValue(value: Any): String = when (value) {
        is Double -> {
            val rounded = (value * 10).roundToInt() / 10.0
            if (rounded == rounded.toInt().toDouble()) rounded.toInt().toString()
            else rounded.toString()
        }
        else -> value.toString()
    }
}
