/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * DebugControlReceiver — debug-build-only adb hook for automated testing.
 *
 * Loads a GPX from a file path and starts/stops a ride without touching the UI.
 * START_GHOST drives the built-in simulator; START_GPS leaves the ride to real
 * location fixes, so an adb mock-location provider (tools/mock-route.sh) can
 * drive it along the route. Declared only in app/src/debug/AndroidManifest.xml,
 * so it is absent from release builds.
 *
 * Ghost ride (simulated movement):
 *   adb shell am broadcast \
 *     -a com.crazycapy.randonneur.debug.START_GHOST \
 *     -n com.crazycapy.randonneur/.debug.DebugControlReceiver \
 *     --es route /data/local/tmp/ghost_ride.gpx \
 *     --ei timeScale 1 --ei speedKmh 28 --ez reverse false --ez darkMap true
 *
 * Real-GPS ride (drive with an adb mock location provider):
 *   adb shell am broadcast \
 *     -a com.crazycapy.randonneur.debug.START_GPS \
 *     -n com.crazycapy.randonneur/.debug.DebugControlReceiver \
 *     --es route /data/local/tmp/route.gpx --ez darkMap true
 *
 * Inject heart rate (debug path; no BLE hardware needed):
 *   adb shell am broadcast \
 *     -a com.crazycapy.randonneur.debug.SET_HR \
 *     -n com.crazycapy.randonneur/.debug.DebugControlReceiver \
 *     --ei bpm 142
 *
 * Inject cadence and power:
 *   adb shell am broadcast \
 *     -a com.crazycapy.randonneur.debug.SET_CADENCE \
 *     -n com.crazycapy.randonneur/.debug.DebugControlReceiver \
 *     --ei rpm 86
 *   adb shell am broadcast \
 *     -a com.crazycapy.randonneur.debug.SET_POWER \
 *     -n com.crazycapy.randonneur/.debug.DebugControlReceiver \
 *     --ei watts 214
 *
 * Stop:
 *   adb shell am broadcast \
 *     -a com.crazycapy.randonneur.debug.STOP \
 *     -n com.crazycapy.randonneur/.debug.DebugControlReceiver
 */
package com.crazycapy.randonneur.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.crazycapy.randonneur.ble.BleCyclingProvider
import com.crazycapy.randonneur.ble.BleHrProvider
import com.crazycapy.randonneur.cache.RouteCache
import com.crazycapy.randonneur.coros.CorosActivityDetail
import com.crazycapy.randonneur.coros.CorosController
import com.crazycapy.randonneur.coros.CorosLatestActivity
import com.crazycapy.randonneur.coros.CorosRideSync
import com.crazycapy.randonneur.coros.CorosScheduledWorkout
import com.crazycapy.randonneur.coros.CorosSection
import com.crazycapy.randonneur.coros.CorosSnapshot
import com.crazycapy.randonneur.coros.CorosStatus
import com.crazycapy.randonneur.gpx.Track
import com.crazycapy.randonneur.gpx.TrackLoader
import com.crazycapy.randonneur.service.NavigationService
import com.crazycapy.randonneur.state.RideStore
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class DebugControlReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        try {
            when (intent.action) {
                ACTION_START_GHOST -> startGhost(context, intent)
                ACTION_START_GPS -> startGps(context, intent)
                ACTION_PREFILL -> startPrefill(context, intent)
                ACTION_BENCH -> startBench(context, intent)
                ACTION_SET_HR -> setHr(context, intent)
                ACTION_SET_CADENCE -> setCadence(context, intent)
                ACTION_SET_POWER -> setPower(context, intent)
                ACTION_SET_COROS_FIXTURE -> setCorosFixture(intent)
                ACTION_CLEAR_COROS_FIXTURE -> CorosController.applyDebugFixture(
                    connected = false,
                    statusOverride = CorosStatus.NOT_CONNECTED,
                )
                ACTION_STOP -> { RideStore.precacheAskSuppressed = false; NavigationService.stop(context) }
                else -> {}
            }
        } catch (e: Exception) {
            // Android 12+ blocks starting a service from the background; the
            // script brings the app to the foreground first, but never crash.
            Log.e(TAG, "Action ${intent.action} failed", e)
        }
    }

    private fun setHr(context: Context, intent: Intent) {
        BleHrProvider.init(context.applicationContext)
        val bpm = intent.getIntExtra(EXTRA_BPM, -1)
        BleHrProvider.setDebugHr(bpm.takeIf { it > 0 })
        Log.i(TAG, "Injected HR ${if (bpm > 0) "$bpm bpm" else "cleared"}")
    }

    private fun setCadence(context: Context, intent: Intent) {
        BleCyclingProvider.init(context.applicationContext)
        val rpm = intent.getIntExtra(EXTRA_RPM, -1)
        BleCyclingProvider.setDebugCadence(rpm.takeIf { it > 0 })
        Log.i(TAG, "Injected cadence ${if (rpm > 0) "$rpm rpm" else "cleared"}")
    }

    private fun setPower(context: Context, intent: Intent) {
        BleCyclingProvider.init(context.applicationContext)
        val watts = intent.getIntExtra(EXTRA_WATTS, -1)
        BleCyclingProvider.setDebugPower(watts.takeIf { it > 0 })
        Log.i(TAG, "Injected power ${if (watts > 0) "$watts W" else "cleared"}")
    }

    /** Loads the route named by [EXTRA_ROUTE], restricted to the adb staging dir. */
    private fun loadRoute(intent: Intent): Track? {
        val path = intent.getStringExtra(EXTRA_ROUTE)
        if (path.isNullOrBlank()) {
            Log.e(TAG, "No route path supplied")
            return null
        }
        // Only read routes from the adb staging directory (the script pushes
        // there); refuse anything else so an exported broadcast can't be used
        // to read arbitrary files.
        val file = try {
            File(path).canonicalFile
        } catch (e: Exception) {
            Log.e(TAG, "Bad route path: $path", e)
            return null
        }
        val allowed = File("/data/local/tmp").canonicalPath + File.separator
        if (!file.path.startsWith(allowed)) {
            Log.e(TAG, "Refusing route outside $allowed: ${file.path}")
            return null
        }
        if (!file.exists()) {
            Log.e(TAG, "Route file not found: $path")
            return null
        }
        return try {
            TrackLoader.loadString(file.readText(), file.nameWithoutExtension)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load route", e)
            null
        }
    }

    /** Seeds the resume/deviation fields shared by both ride modes. */
    private fun seedRide(intent: Intent, track: Track) {
        RideStore.precacheAskSuppressed = true
        RideStore.track = track
        RideStore.status = "Route loaded: ${track.name}"
        RideStore.reverse = intent.getBooleanExtra(EXTRA_REVERSE, false)
        RideStore.darkMap = intent.getBooleanExtra(EXTRA_DARK_MAP, true)
        val startM = intent.numberExtra(EXTRA_START_M, 0.0)
        RideStore.resumeAlongM = startM.takeIf { it > 0.0 }
        RideStore.resumeElapsedSec = null
        RideStore.resumeRouteName = null
    }

    private fun startGhost(context: Context, intent: Intent) {
        val track = loadRoute(intent) ?: return
        seedRide(intent, track)
        RideStore.ghostTimeScale = intent.numberExtra(EXTRA_TIME_SCALE, 1.0)
        RideStore.ghostSpeedKmh = intent.numberExtra(EXTRA_SPEED_KMH, 28.0)
        NavigationService.startGhost(context)
        Log.i(TAG, "Started ghost ride on ${track.name} " +
            "(x${RideStore.ghostTimeScale}, ${RideStore.ghostSpeedKmh} km/h, " +
            "reverse=${RideStore.reverse})")
    }

    private fun startGps(context: Context, intent: Intent) {
        val track = loadRoute(intent) ?: return
        seedRide(intent, track)
        NavigationService.startGps(context)
        Log.i(TAG, "Started GPS ride on ${track.name} " +
            "(resume=${RideStore.resumeAlongM ?: 0.0}, reverse=${RideStore.reverse})")
    }

    private fun startBench(context: Context, intent: Intent) {
        val track = loadRoute(intent) ?: return
        RideStore.precacheAskSuppressed = true
        RideStore.track = track
        RideStore.darkMap = intent.getBooleanExtra(EXTRA_DARK_MAP, false)
        val mode = intent.getStringExtra(EXTRA_BENCH_MODE) ?: "live"
        val iterations = intent.getIntExtra(EXTRA_ITERATIONS, 100)
        val durationSec = intent.getIntExtra(EXTRA_BENCH_SECONDS, 0)
        val sleepMs = intent.getLongExtra(EXTRA_BENCH_SLEEP_MS, 0L)
        val targetRps = intent.getIntExtra(EXTRA_TARGET_RPS, 0)
        BenchRunner.run(context, track, mode, iterations, durationSec, sleepMs, targetRps)
        Log.i(TAG, "Started bench mode=$mode iterations=$iterations duration=${durationSec}s rps=$targetRps")
    }

    private fun startPrefill(context: Context, intent: Intent) {
        val track = loadRoute(intent) ?: return
        RideStore.precacheAskSuppressed = true
        RideStore.track = track
        RideStore.darkMap = intent.getBooleanExtra(EXTRA_DARK_MAP, true)
        val tilesOnly = intent.getBooleanExtra(EXTRA_TILES_ONLY, false)
        val marker = File(context.filesDir, "prefill.done")
        marker.delete()
        RouteCache.preCache(context, track, tilesOnly) {
            runCatching {
                marker.writeText("${if (tilesOnly) "tiles" else "full"} ${System.currentTimeMillis()}")
            }
        }
        Log.i(TAG, "Started prefill of ${track.name} (tilesOnly=$tilesOnly)")
    }


    private fun setCorosFixture(intent: Intent) {
        val error = intent.getStringExtra(EXTRA_COROS_ERROR)
        val connected = intent.getBooleanExtra(EXTRA_COROS_CONNECTED, error == null)
        val today = LocalDate.now()
        val startOfDay = today.atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
        val title = intent.getStringExtra(EXTRA_COROS_WORKOUT) ?: "Endurance ride"
        val workouts = listOf(
            CorosScheduledWorkout(
                id = "debug-today",
                title = title,
                date = today.toString(),
                startTimestampSec = startOfDay + 9 * 3600,
                durationSec = 3600.0,
                distanceM = 42_000.0,
                sportType = 1,
                status = "planned",
            ),
            CorosScheduledWorkout(
                id = "debug-next",
                title = "Recovery spin",
                date = today.plusDays(2).toString(),
                startTimestampSec = today.plusDays(2).atStartOfDay(ZoneId.systemDefault())
                    .toEpochSecond() + 10 * 3600,
                durationSec = 2400.0,
                distanceM = 20_000.0,
                sportType = 1,
                status = "planned",
            ),
        )
        val now = System.currentTimeMillis()
        val snapshot = CorosSnapshot(
            activities = CorosSection(listOf("Debug activity · 2026-11-29 · 42 km")),
            hrv = CorosSection(listOf("HRV 62 ms")),
            recovery = CorosSection(listOf("Recovery 84%")),
            schedule = CorosSection(emptyList()),
            fetchedAtMs = now,
        )
        val latest = if (error == null) {
            CorosLatestActivity(
                detail = CorosActivityDetail(
                    labelId = "debug-activity",
                    sportType = 1,
                    title = "Debug ride",
                    date = today.toString(),
                    startTimestampSec = startOfDay + 8 * 3600,
                    durationSec = 3600.0,
                    distanceM = 42_000.0,
                    avgHr = 138,
                    maxHr = 171,
                    avgCadence = 84,
                    maxCadence = 102,
                    avgPowerW = 186,
                    maxPowerW = 420,
                    trainingLoad = 92.0,
                    trainingEffect = 3.1,
                ),
            )
        } else {
            null
        }
        val rideId = intent.getStringExtra(EXTRA_COROS_RIDE_ID)
        val syncStates = if (rideId.isNullOrBlank()) {
            emptyMap()
        } else {
            mapOf(
                rideId to CorosRideSync(
                    error = error,
                    message = intent.getStringExtra(EXTRA_COROS_SYNC_MESSAGE),
                    attemptMs = now,
                    completedAtMs = now,
                ),
            )
        }
        CorosController.applyDebugFixture(
            connected = connected,
            statusOverride = if (error != null) CorosStatus.ERROR else CorosStatus.CONNECTED,
            schedule = workouts,
            snapshotData = if (error == null) snapshot else null,
            latest = latest,
            syncStates = syncStates,
            errorText = error,
        )
        Log.i(TAG, "Installed COROS debug fixture (connected=$connected, error=$error)")
    }

    /** Reads a numeric extra regardless of whether it was sent as int/long/float/double/string. */
    private fun Intent.numberExtra(key: String, default: Double): Double =
        when (val v = extras?.get(key)) {
            is Double -> v
            is Float -> v.toDouble()
            is Int -> v.toDouble()
            is Long -> v.toDouble()
            is String -> v.toDoubleOrNull() ?: default
            else -> default
        }

    companion object {
        private const val TAG = "DebugControlReceiver"
        const val ACTION_START_GHOST = "com.crazycapy.randonneur.debug.START_GHOST"
        const val ACTION_START_GPS = "com.crazycapy.randonneur.debug.START_GPS"
        const val ACTION_PREFILL = "com.crazycapy.randonneur.debug.PREFILL"
        const val ACTION_BENCH = "com.crazycapy.randonneur.debug.BENCH"
        const val ACTION_SET_HR = "com.crazycapy.randonneur.debug.SET_HR"
        const val ACTION_SET_CADENCE = "com.crazycapy.randonneur.debug.SET_CADENCE"
        const val ACTION_SET_POWER = "com.crazycapy.randonneur.debug.SET_POWER"
        const val ACTION_SET_COROS_FIXTURE = "com.crazycapy.randonneur.debug.SET_COROS_FIXTURE"
        const val ACTION_CLEAR_COROS_FIXTURE = "com.crazycapy.randonneur.debug.CLEAR_COROS_FIXTURE"
        const val ACTION_STOP = "com.crazycapy.randonneur.debug.STOP"
        const val EXTRA_BPM = "bpm"
        const val EXTRA_RPM = "rpm"
        const val EXTRA_WATTS = "watts"
        const val EXTRA_ROUTE = "route"
        const val EXTRA_TIME_SCALE = "timeScale"
        const val EXTRA_SPEED_KMH = "speedKmh"
        const val EXTRA_REVERSE = "reverse"
        const val EXTRA_DARK_MAP = "darkMap"
        const val EXTRA_START_M = "startM"
        const val EXTRA_TILES_ONLY = "tilesOnly"
        const val EXTRA_BENCH_MODE = "benchMode"
        const val EXTRA_ITERATIONS = "iterations"
        const val EXTRA_BENCH_SECONDS = "benchSeconds"
        const val EXTRA_BENCH_SLEEP_MS = "benchSleepMs"
        const val EXTRA_TARGET_RPS = "targetRps"
        const val EXTRA_COROS_CONNECTED = "connected"
        const val EXTRA_COROS_ERROR = "corosError"
        const val EXTRA_COROS_WORKOUT = "corosWorkout"
        const val EXTRA_COROS_RIDE_ID = "corosRideId"
        const val EXTRA_COROS_SYNC_MESSAGE = "corosSyncMessage"
    }
}
