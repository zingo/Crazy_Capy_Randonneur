/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * RideStore — shared app state: data flow from service through store to UI
 *
 *   NavigationService writes  ->  RideStore (mutableStateOf)  ->  UI reads
 *        |                           |                              |
 *   GPS fixes / events      lat/lon/speed/dist                 recomposition
 *   turn events             beep/nav volume                     turn cards
 *   HR data                 HR bpm radar                        HUD fields
 *
 * Single-writer (the Service thread), multiple readers (Compose UI, TTS).
 * Persistence handled by RouteStore.
 */
package com.crazycapy.randonneur.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.crazycapy.randonneur.cache.OfflineDetailStrategy
import com.crazycapy.randonneur.cache.OfflineThemeMode
import com.crazycapy.randonneur.cache.OfflineTuning
import com.crazycapy.randonneur.coros.CorosRegion
import com.crazycapy.randonneur.gpx.Track
import com.crazycapy.randonneur.radar.RadarVehicle
import com.crazycapy.randonneur.voice.SpeechMarker

/**
 * App-level state shared between the Activity (share target), the foreground
 * [com.crazycapy.randonneur.service.NavigationService] and the Compose UI.
 *
 * Write frequency is low (a few Hz) and it is only observed when the screen is
 * on and the app is in front, so it costs nothing while the display is off.
 */
object RideStore {
    var track: Track? by mutableStateOf(null)

    /** Human-readable one-liner for the bottom bar / notification. */
    var status: String? by mutableStateOf(null)

    var active: Boolean by mutableStateOf(false)

    var paused: Boolean by mutableStateOf(false)
    var mode: RideMode by mutableStateOf(RideMode.IDLE)

    // ---- Ride configuration ----

    /** Riding the route from its end back to its start. */
    var reverse: Boolean by mutableStateOf(false)

    /** Where the last ride stopped along the route (resume point), or null. */
    var resumeAlongM: Double? by mutableStateOf(null)

    /** Elapsed seconds of the last ride, for the resume prompt. */
    var resumeElapsedSec: Long? by mutableStateOf(null)

    /** Reverse flag of the last ride, for the resume prompt. */
    var resumeReversed: Boolean by mutableStateOf(false)

    /** Name of the route the last ride used. */
    var resumeRouteName: String? by mutableStateOf(null)

    // ---- Configurable behavior (settings menu) ----

    /** Show the next-turn corner popup while riding. */
    var nextTurnPopupEnabled: Boolean by mutableStateOf(true)

    /** Keep refreshing the notification every second while riding. */
    var notificationEnabled: Boolean by mutableStateOf(true)

    /** Request audio focus so other apps pause while guidance speaks. */
    var duckMusicEnabled: Boolean by mutableStateOf(true)

    /** Turn-beep loudness (0 = off). 0-100 scale. */
    var beepVolume: Int by mutableStateOf(32)

    /** Spoken-guidance loudness (0 = off). 0-100 scale. */
    var navVolume: Int by mutableStateOf(80)

    /** Ask to pre-cache a route's turn previews (and warm its tiles) after loading it. */
    var precacheEnabled: Boolean by mutableStateOf(true)

    /** Default detail for offline route packs; also remembers the last dialog choice. */
    var offlineDetailStrategy: OfflineDetailStrategy by mutableStateOf(OfflineDetailStrategy.STANDARD)

    /** Whether the prepare dialog also downloads the other map theme by default. */
    var offlineThemeMode: OfflineThemeMode by mutableStateOf(OfflineThemeMode.ASK)

    /** Last "also prepare the other map theme" choice from the prepare dialog. */
    var offlinePrepareBothThemes: Boolean by mutableStateOf(false)

    /** Map-pack storage budget in MB (0 = unlimited). */
    var offlineStorageCapMb: Int by mutableStateOf(1024)

    /** Remove/flag packs older than this many days (0 = never). */
    var offlineExpiryDays: Int by mutableStateOf(0)

    /** Delete expired packs automatically on app start (keeps them when off). */
    var offlineAutoDeleteExpired: Boolean by mutableStateOf(false)

    /** Corridor segment length in km (2–50). */
    var offlineSegmentKm: Double by mutableStateOf(OfflineTuning.DEFAULT_SEGMENT_KM)

    /** Corridor padding either side in km (0.5–10). */
    var offlineCorridorPadKm: Double by mutableStateOf(OfflineTuning.DEFAULT_CORRIDOR_PAD_KM)

    /** High-detail turn box in km (0.25–5). */
    var offlineTurnBoxKm: Double by mutableStateOf(OfflineTuning.DEFAULT_TURN_PAD_KM)

    /** Zoom ceiling for high-detail map tiles (13–16). */
    var offlineHighMaxZoom: Int by mutableStateOf(OfflineTuning.DEFAULT_MAX_ZOOM)

    fun offlineTuning(): OfflineTuning = OfflineTuning.fromSettings(
        segmentKm = offlineSegmentKm,
        corridorPadKm = offlineCorridorPadKm,
        turnPadKm = offlineTurnBoxKm,
        maxZoom = offlineHighMaxZoom,
    )

    fun defaultPrepareBothThemes(): Boolean = when (offlineThemeMode) {
        OfflineThemeMode.OFF -> false
        OfflineThemeMode.ALWAYS -> true
        OfflineThemeMode.ASK -> offlinePrepareBothThemes
    }

    const val DEFAULT_RWGPS_URL = "https://ridewithgps.com/users/10936047"

    var rwgpsUrl: String by mutableStateOf(DEFAULT_RWGPS_URL)

    // ---- Next-turn preview ----

    /** Index (into TurnFinder.find's sorted turn list) of the upcoming turn, for cache lookup. */
    var nextTurnIndex: Int? by mutableStateOf(null)

    var precacheAskSuppressed: Boolean by mutableStateOf(false)

    // ---- Live off-route state ----

    var offRouteActive: Boolean by mutableStateOf(false)
    var offRouteM: Double by mutableStateOf(0.0)

    /** Absolute bearing to the nearest route point (0 = north, 90 = east). */
    var offRouteBearingDeg: Double by mutableStateOf(0.0)

    /** Rider acknowledged they are off route; suppress repeat reminders. */
    var offRouteAcknowledged: Boolean by mutableStateOf(false)

    // ---- Next-turn corner popup cache (updated by the service per fix) ----

    var nextTurnPopupVisible: Boolean by mutableStateOf(false)

    var nextTurnDegrees: Double? by mutableStateOf(null)
    var nextTurnM: Double? by mutableStateOf(null)
    var nextTurnAfterDegrees: Double? by mutableStateOf(null)
    var nextTurnAfterM: Double? by mutableStateOf(null)
    var upcomingRoute: List<Pair<Double, Double>> by mutableStateOf(emptyList())

    /** Latest known rider position (the snapped-to-route fix if available). */
    var lat: Double? by mutableStateOf(null)
    var lon: Double? by mutableStateOf(null)

    /** Course over ground, degrees from north (clockwise), null while stationary/unknown. */
    var bearing: Double? by mutableStateOf(null)

    /** Distance in metres still to ride. */
    var remainingM: Double? by mutableStateOf(null)

    // ---- Training stats (kept current only while a ride is active) ----

    /** Distance already covered along the route, in metres. */
    var coveredM: Double by mutableStateOf(0.0)

    /** Progress along the route, in metres (projected onto the track). */
    var routeM: Double by mutableStateOf(0.0)

    /** Distance actually ridden, integrated from fixes (off-route included). */
    var riddenM: Double by mutableStateOf(0.0)

    /** Decimated breadcrumb of the ridden path (lat, lon). */
    var riddenPoints: List<RidePoint> by mutableStateOf(emptyList())

    /** Total route length, in metres (convenience mirror of track.lengthMeters). */
    var totalM: Double by mutableStateOf(0.0)

    /** Instantaneous speed in km/h (0 while standing still). */
    var speedKmh: Double by mutableStateOf(0.0)

    var maxSpeedKmh: Double by mutableStateOf(0.0)

    var ascentM: Double by mutableStateOf(0.0)
    var descentM: Double by mutableStateOf(0.0)
    var autoPaused: Boolean by mutableStateOf(false)
    var totalElapsedSec: Long by mutableStateOf(0L)
    var gpsIntervalSec: Int by mutableStateOf(3)

    /** High-rate sidecar sampling intervals, independent of the GPS rate. */
    var hrRecordIntervalSec: Int by mutableStateOf(SensorRecording.DEFAULT_INTERVAL_SEC)
    var cadenceRecordIntervalSec: Int by mutableStateOf(SensorRecording.DEFAULT_INTERVAL_SEC)
    var powerRecordIntervalSec: Int by mutableStateOf(SensorRecording.DEFAULT_INTERVAL_SEC)

    var lastRideSummary: RideHistory.SavedRide? by mutableStateOf(null)
    var shortcutRequest: String? by mutableStateOf(null)
    var freeStartLat: Double? = null
    var freeStartLon: Double? = null
    var homeDistanceM: Double by mutableStateOf(0.0)
    var homeBearingDeg: Double? by mutableStateOf(null)
    var pausedSec: Long by mutableStateOf(0L)

    /** Rolling average speed since ride start, km/h. */
    var avgSpeedKmh: Double by mutableStateOf(0.0)

    /** Wall-clock seconds elapsed since ride start. */
    var elapsedSec: Long by mutableStateOf(0L)

    /** Heart rate in bpm, or null when no sensor connected. */
    var hr: Int? by mutableStateOf(null)

    /** Last heart-rate strap chosen in Settings, offered for reconnect. */
    var hrDeviceAddress: String? by mutableStateOf(null)
    var hrDeviceName: String? by mutableStateOf(null)

    /** Reconnect the saved strap on app/ride start until the rider disconnects. */
    var hrAutoConnect: Boolean by mutableStateOf(true)

    var cadenceRpm: Int? by mutableStateOf(null)
    var cadenceSource: SensorSource? by mutableStateOf(null)
    var powerWatts: Int? by mutableStateOf(null)
    var powerSource: SensorSource? by mutableStateOf(null)

    var cyclingDeviceAddress: String? by mutableStateOf(null)
    var cyclingDeviceName: String? by mutableStateOf(null)

    /** Reconnect the saved cycling sensor on app/ride start until the rider disconnects. */
    var cyclingAutoConnect: Boolean by mutableStateOf(true)

    fun applyCadence(value: Int?, source: SensorSource?) {
        applyReading(value, source, cadenceSource) { v, s ->
            cadenceRpm = v
            cadenceSource = s
        }
    }

    fun applyPower(value: Int?, source: SensorSource?) {
        applyReading(value, source, powerSource) { v, s ->
            powerWatts = v
            powerSource = s
        }
    }

    private fun applyReading(
        value: Int?,
        source: SensorSource?,
        currentSource: SensorSource?,
        set: (Int?, SensorSource?) -> Unit,
    ) {
        if (value == null) {
            if (currentSource == null || currentSource == source) set(null, null)
            return
        }
        if (currentSource != null && source != null && currentSource.priority > source.priority) return
        set(value, source)
    }

    // ---- POI / waypoint guidance ----

    /** Name of the next waypoint along the route, if any. */
    var nextPoiName: String? by mutableStateOf(null)

    /** Distance along the route to the next waypoint, metres. */
    var nextPoiM: Double? by mutableStateOf(null)

    /** 1-based checkpoint number of the next waypoint, or null. */
    var nextPoiIndex: Int? by mutableStateOf(null)

    /** True while the map should keep drawing updates (screen on + app in front). */
    var mapVisible: Boolean by mutableStateOf(false)

    /** Preferred map style: dark by default (OLED screens drain less). */
    var darkMap: Boolean by mutableStateOf(true)

    /** Current map zoom level (updated by camera listener, for HUD debug). */
    var mapZoomLevel: Double by mutableStateOf(0.0)

    /** Current map bearing in degrees (0 = north up). */
    var mapBearing: Double by mutableStateOf(0.0)

    /** COROS data server region; changing it invalidates a stored sign-in. */
    var corosRegion: CorosRegion by mutableStateOf(CorosRegion.AUTO)

    /** Master switch for the live rear-radar integration (overlay app): when
     *  false nothing is bound or streamed, to save battery. */
    var radarIntegrationEnabled: Boolean by mutableStateOf(true)

    /** Whether the overlay app's on-screen radar overlay should be shown. */
    var radarOverlayVisible: Boolean by mutableStateOf(true)

    /** Latest rear-radar targets (empty when inactive or disabled). */
    var radarTargets: List<RadarVehicle> by mutableStateOf(emptyList())

    /** The overlay app is installed, permitted and bound (may still be idle). */
    var radarAvailable: Boolean by mutableStateOf(false)

    /**
     * The rider has allowed this app to read the radar; binding does not.
     * Null until the overlay app has answered, so a granted rider is not shown
     * the prompt for the moment a bind takes to land.
     */
    var radarGranted: Boolean? by mutableStateOf(null)

    /** Non-null when the consent screen returned an error the rider should see. */
    var consentError: String? by mutableStateOf(null)

    /** The rear radar is currently connected through the overlay app. */
    var radarConnected: Boolean by mutableStateOf(false)

    /** Timestamp when radar connection was lost; drives the cone fade-out.
     *  Null when connected or when the fade-out has finished. */
    var radarLostAtMs: Long? by mutableStateOf(null)

    /** Rear-radar battery %, or null when unknown / not connected. */
    var radarBatteryPercent: Int? by mutableStateOf(null)

    /** True while the rear radar's tail light is forced on (solid) via the overlay app. */
    var radarLightOn: Boolean by mutableStateOf(false)

    /** True while the ghost sim is feeding targets; false when user toggles it off mid-ride. */
    var radarSimConnected: Boolean by mutableStateOf(false)

    // ---- Ghost ride stuff ----

    /** Mode (GPS or ghost) of the last ride, so resume starts the same way. */
    var resumeMode: RideMode by mutableStateOf(RideMode.GPS)

    /** Ghost-ride speed-up factor (1x = real time). */
    var ghostTimeScale: Double by mutableStateOf(90.0)

    /** Ghost-ride cruise speed in km/h. */
    var ghostSpeedKmh: Double by mutableStateOf(28.0)

    /** Show the in-ride speed/× scaling controls during a ghost ride (hide for clean screenshots). */
    var showGhostControls: Boolean by mutableStateOf(true)

    /** Recorded spoken clips with their trigger location (populated by the headless generator). */
    var speechMarkers: List<SpeechMarker> by mutableStateOf(emptyList())

    /** Show the speech-marker overlay on the map (transient debug toggle). */
    var speechMarkersVisible: Boolean by mutableStateOf(false)

    // ---- Rear-radar (simulated in ghost rides, real stream from overlay app) ----

    /** Spawn fake overtaking traffic during ghost rides. */
    var radarSimEnabled: Boolean by mutableStateOf(true)


    fun reset() {
        active = false
        paused = false
        mode = RideMode.IDLE
        lat = null
        lon = null
        bearing = null
        remainingM = null
        coveredM = 0.0
        routeM = 0.0
        riddenM = 0.0
        riddenPoints = emptyList()
        totalM = 0.0
        speedKmh = 0.0
        maxSpeedKmh = 0.0
        ascentM = 0.0
        descentM = 0.0
        autoPaused = false
        totalElapsedSec = 0L
        pausedSec = 0L
        freeStartLat = null
        freeStartLon = null
        homeDistanceM = 0.0
        homeBearingDeg = null
        avgSpeedKmh = 0.0
        elapsedSec = 0L
        hr = null
        cadenceRpm = null
        cadenceSource = null
        powerWatts = null
        powerSource = null
        nextPoiName = null
        nextPoiM = null
        nextPoiIndex = null
        status = null
        offRouteActive = false
        offRouteM = 0.0
        offRouteBearingDeg = 0.0
        offRouteAcknowledged = false
        nextTurnDegrees = null
        nextTurnM = null
        nextTurnAfterDegrees = null
        nextTurnAfterM = null
        upcomingRoute = emptyList()
        nextTurnPopupVisible = false
        radarTargets = emptyList()
        radarLostAtMs = null
        radarSimConnected = false
        speechMarkers = emptyList()
    }
}
