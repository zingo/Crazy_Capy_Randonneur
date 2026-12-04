/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * NavEngine — track-following state-machine navigation lifecycle
 *
 *   ┌──────┐   loadTrack    ┌───────────┐   turn     ┌──────────────┐
 *   │ IDLE │ ─────────────> │ GPS/GHOST │ ────────>  │ TurnApproach │
 *   └──────┘ <───────────── └───────────┘ <───────── └──────────────┘
 *      ^         arrived          |      turn passed     |
 *      |                          v                      v
 *      └───────────────────── ARRIVED ◄──── TurnPassed ◄─┘
 *
 *  ┌─ OffRoute ─────────────────────────────────────┐
 *  │  last fix was off the polyline                  │
 *  │  → emits OffRoute( distance, return bearing )   │
 *  │  → OffRouteStill only after meaningful progress │
 *  │  → BackOnRoute at a tighter rejoin threshold    │
 *  └──────────────────────────────────────────────────┘
 *
 * Pure Kotlin, no Android deps, fully unit-testable.
 */
package com.crazycapy.randonneur.nav

import com.crazycapy.randonneur.gpx.Track
import com.crazycapy.randonneur.gpx.TrackPoint
import kotlin.math.cos

private const val KMH_TO_MS = 3.6
private const val TURN_PASSED_BUFFER_M = 10.0
private const val LOOKAHEAD_BUFFER_M = 5.0
private const val SNAP_WINDOW_SEGMENTS = 120
private const val TURN_PREVIEW_AFTER_M = 55.0

/** Track-following navigation engine. Pure Kotlin (no Android deps). */
class NavEngine(initialTrack: Track? = null) {

    var track: Track? = initialTrack
        private set

    private var turns = emptyList<Turn>()
        private set

    /** Direction-resolved track the cursor lives on (reversed when [reverse]). */
    private var activeTrack: Track? = null

    /** True when the route is being ridden from the end to the start. */
    var reverse: Boolean = false
        private set

    /** Monotonic cursor along the active route, meters. */
    var distanceAlongM = 0.0
        private set

    private var segmentIndex = 0
    private var turnCursor = 0
    private var nextTurnPos = -1
    private val announcedLeadSecondsByTurn = HashMap<Int, MutableSet<Int>>()
    private var nearAnnouncedTurns = HashSet<Int>()
    private var nowAnnouncedTurns = HashSet<Int>()
    private var arrived = false
    private var offRoute = false
    private val offRouteTracker = OffRouteTracker()
    private var lastGoStraightAtM = 0.0

    /** Distance beyond which we consider ourselves off the route. */
    var offRouteThresholdM = 45.0

    /** Tighter distance within which we consider ourselves back on the route.
     *  Must be below [offRouteThresholdM] so the boundary does not chatter. */
    var backOnRouteThresholdM = 25.0

    /** Time-based advance notices (seconds before the turn), speed dependent. */
    var approachLeadSeconds = listOf(50, 20)

    /** Meters before a turn that trigger the near-turn notice (with distance to the next). */
    var nearWindowM = 200.0

    /** Seconds before a turn (at current speed) that trigger the final "turn now". */
    var nowAdvanceSeconds = 3.0

    /** Lower bound for the "turn now" window so slow riding still warns before the turn. */
    var nowWindowMinM = 15.0

    /** Fallback meters-before-a-turn window used when the current speed is unknown. */
    var nowWindowM = 60.0

    /** Beyond this distance the engine emits periodic "go on for x.x km" notices. */
    var farWindowM = 500.0

    /** Every N meters of progress, while the next turn is far, emit a GoStraight notice. */
    var goStraightEveryM = 1000.0

    private val listeners = ArrayList<(NavEvent) -> Unit>()

    init {
        initialTrack?.let { setTrack(it) }
    }

    fun setTrack(track: Track) {
        this.track = track
        reverse = false
        activeTrack = track
        resetForTrack(track)
    }

    /** Flip the riding direction mid-ride. The next fix re-snaps to the route,
     *  so the cursor carries on from the rider's current position. */
    fun setReverse(enabled: Boolean) {
        val t = track ?: return
        if (enabled == reverse) return
        reverse = enabled
        activeTrack = if (enabled) t.reversed() else t
        resetForTrack(activeTrack!!)
    }

    private fun resetForTrack(track: Track) {
        this.turns = TurnFinder.find(track)
        this.segmentIndex = 0
        this.turnCursor = 0
        this.nextTurnPos = -1
        this.distanceAlongM = 0.0
        this.announcedLeadSecondsByTurn.clear()
        this.nearAnnouncedTurns.clear()
        this.nowAnnouncedTurns.clear()
        this.lastGoStraightAtM = -goStraightEveryM
        this.arrived = false
        this.offRoute = false
        this.offRouteTracker.reset()
    }

    fun addListener(listener: (NavEvent) -> Unit) {
        listeners.add(listener)
    }

    /** Snap and advance the engine with a raw GPS fix. [speedKmh] estimated current speed (0 if unknown). */
    fun update(lat: Double, lon: Double, speedKmh: Double = 0.0) {
        val track = activeTrack ?: return
        if (track.points.size < 2) return

        val snap = snapToRoute(track, lat, lon)
        val leaving = snap.distM > offRouteThresholdM
        val stillOut = snap.distM > backOnRouteThresholdM
        val offTrack = if (offRoute) stillOut else leaving

        if (offTrack) {
            offRoute = true
            val prompt = offRouteTracker.onOffRouteFix(snap.distM)
            if (prompt != OffRoutePrompt.NONE) {
                val bearingToRoute = Geo.bearingDegrees(lat, lon, snap.nearest.first, snap.nearest.second)
                val event = if (prompt == OffRoutePrompt.FIRST) {
                    NavEvent.OffRoute(lat, lon, snap.nearest, snap.distM, bearingToRoute)
                } else {
                    NavEvent.OffRouteStill(lat, lon, snap.nearest, snap.distM, bearingToRoute)
                }
                listeners.forEach { it(event) }
            }
            return
        }

        if (offRoute) {
            offRoute = false
            offRouteTracker.onBackOnRoute()
            listeners.forEach { it(NavEvent.BackOnRoute(lat, lon)) }
        }

        if (snap.alongM > distanceAlongM) distanceAlongM = snap.alongM

        if (!arrived && distanceAlongM >= track.lengthMeters - TURN_PASSED_BUFFER_M) {
            arrived = true
            listeners.forEach { it(NavEvent.Arrived(lat, lon)) }
        }

        val next = peekNextTurn()
        if (next != null) {
            val dist = next.distAlongM - distanceAlongM

            // Time-based advance notices: when within N seconds (at current speed)
            // of the turn, announce the approach. Speed gates the distance.
            if (speedKmh > 0.0) {
                val announced = announcedLeadSecondsByTurn.getOrPut(next.index) { HashSet() }
                for (leadS in approachLeadSeconds) {
                    if (announced.contains(leadS)) continue
                    val leadM = speedKmh * leadS / KMH_TO_MS
                    if (dist > nowWindowM && dist <= leadM + 1.0) {
                        announced.add(leadS)
                        listeners.forEach { it(NavEvent.TurnApproachAt(next, leadS, dist.coerceAtLeast(0.0))) }
                    }
                }
            }

            // Near-turn notice: within a fixed window, plus the gap to the next turn.
            if (dist <= nearWindowM && nearAnnouncedTurns.add(next.index)) {
                val after = peekTurnAfter(next.position)
                val gap = after?.let { it.distAlongM - next.distAlongM }
                listeners.forEach { it(NavEvent.TurnNear(next, dist.coerceAtLeast(0.0), after, gap)) }
            }

            // Final "turn now" notice. Timed close to the turn (2-4 s ahead at the
            // current speed), not a fixed distance, so it never fires across a
            // previous turn on routes with tight consecutive turns.
            val nowWin = if (speedKmh > 0.0) {
                (speedKmh * nowAdvanceSeconds / KMH_TO_MS).coerceIn(nowWindowMinM, nowWindowM)
            } else {
                nowWindowM
            }
            if (dist <= nowWin && nowAnnouncedTurns.add(next.index)) {
                listeners.forEach { it(NavEvent.TurnNow(next)) }
            }

            // While the next turn is far ahead, periodically say "go on for x.x km".
            if (dist > farWindowM) {
                val sinceLast = distanceAlongM - lastGoStraightAtM
                if (sinceLast < 0.0 || sinceLast >= goStraightEveryM) {
                    lastGoStraightAtM = distanceAlongM
                    listeners.forEach { it(NavEvent.GoStraight(dist)) }
                }
            }
        }

        // Fire TurnPassed for any turn we've now left behind, even if it wasn't
        // picked up by peekNextTurn above.
        while (turnCursor < turns.size && distanceAlongM - turns[turnCursor].distAlongM >= TURN_PASSED_BUFFER_M) {
            val passed = turns[turnCursor]
            turnCursor++
            listeners.forEach { it(NavEvent.TurnPassed(passed)) }
        }

        listeners.forEach {
            it(
                NavEvent.OnTrack(
                    lat = lat,
                    lon = lon,
                    distanceAlongM = distanceAlongM,
                    distanceByRouteM = remainingM,
                    nextTurn = peekNextTurn(),
                    distanceToNextTurnM = distanceToNextTurn,
                )
            )
        }
    }

    /** Jump the cursor to [distanceM] along the active route (mid-route resume),
     *  skipping turns already behind and pre-firing bookkeeping so no old
     *  announcements repeat. The next [update] snaps to the rider's real position. */
    fun seedAlong(distanceM: Double) {
        val t = activeTrack ?: return
        val d = distanceM.coerceIn(0.0, t.lengthMeters)
        distanceAlongM = d
        var i = 0
        while (i < t.points.size - 1 && t.distanceAt(i + 1) < d) i++
        segmentIndex = i
        val firstAhead = turns.indexOfFirst { it.distAlongM > d + LOOKAHEAD_BUFFER_M }
        turnCursor = if (firstAhead < 0) turns.size else firstAhead
        for (j in turnCursor - 1 downTo 0) {
            val tr = turns[j]
            nearAnnouncedTurns.add(tr.index)
            nowAnnouncedTurns.add(tr.index)
            announcedLeadSecondsByTurn[tr.index] = HashSet(approachLeadSeconds)
        }
        // Baseline the go-straight cadence so no boilerplate fires right after
        // the resume; the next "go on for x.x km" comes a full window later.
        lastGoStraightAtM = d
        arrived = false
        offRoute = false
        offRouteTracker.reset()
    }

    fun peekNextTurn(): Turn? {
        val t = activeTrack ?: return null
        for (i in turnCursor until turns.size) {
            val tr = turns[i]
            if (tr.distAlongM > distanceAlongM + LOOKAHEAD_BUFFER_M) {
                nextTurnPos = i
                return tr
            }
        }
        nextTurnPos = -1
        return null
    }

    /** The turn after the next turn, if any (for the "then …" heads-up). */
    fun peekNextNextTurn(): Turn? = peekNextTurn()?.position?.let { peekTurnAfter(it) }

    /** The turn after [turn] in the turns list, if any. */
    private fun peekTurnAfter(position: Int): Turn? {
        val n = position + 1
        return if (n < turns.size) turns[n] else null
    }

    val distanceToNextTurn: Double?
        get() = peekNextTurn()?.let { it.distAlongM - distanceAlongM }

    val remainingM: Double
        get() = (activeTrack?.lengthMeters ?: 0.0) - distanceAlongM

    /** Up to [maxPoints] points from the active route starting [metersAhead] ahead of the
     *  cursor, sampled every [stepM], used to draw the popup's zoomed-in preview. */
    fun upcomingRoute(metersAhead: Double = 300.0, stepM: Double = 30.0, maxPoints: Int = 12): List<TrackPoint> {
        val t = activeTrack ?: return emptyList()
        if (t.points.isEmpty()) return emptyList()
        val pts = ArrayList<TrackPoint>(maxPoints)
        var d = distanceAlongM
        var guard = 0
        while (d <= distanceAlongM + metersAhead && guard < 100 && pts.size < maxPoints) {
            val p = t.pointAtDistance(d) ?: break
            pts.add(p)
            d += stepM
            guard++
        }
        return pts
    }

    /** Points for the turn popup: from the rider to just past the next turn, stepping so
     *  the junction stays in view at any approach distance (zooms in as you get close). */
    fun turnPreview(maxPoints: Int = 22): List<TrackPoint> {
        val turn = peekNextTurn() ?: return emptyList()
        val span = (turn.distAlongM - distanceAlongM).coerceAtLeast(0.0) + TURN_PREVIEW_AFTER_M
        return upcomingRoute(metersAhead = span, stepM = (span / maxPoints).coerceAtLeast(2.0), maxPoints = maxPoints)
    }

    /** Whether the rider is currently outside the route corridor. */
    val isOffRoute: Boolean
        get() = offRoute

    private class SnapResult(
        val seg: Int,
        val alongM: Double,
        val distM: Double,
        val nearest: Pair<Double, Double>,
    )

    private fun snapToRoute(track: Track, lat: Double, lon: Double): SnapResult {
        val n = track.points.size
        val window = SNAP_WINDOW_SEGMENTS
        var lo = (segmentIndex - window).coerceAtLeast(0)
        var hi = (segmentIndex + window + 1).coerceAtMost(n - 1)
        if (distanceAlongM == 0.0) {
            lo = 0
            hi = n - 1
        }

        var best = SnapResult(0, 0.0, Double.MAX_VALUE, track.points[0].toPair())
        for (i in lo until hi) {
            val a = track.points[i]
            val b = track.points[i + 1]
            val d = Geo.pointSegmentDistance(lat, lon, a.lat, a.lon, b.lat, b.lon)
            if (d < best.distM) {
                val xScale = 111_320.0 * cos(Math.toRadians(a.lat))
                val yScale = 111_320.0
                val ax = (lon - a.lon) * xScale
                val ay = (lat - a.lat) * yScale
                val abx = (b.lon - a.lon) * xScale
                val aby = (b.lat - a.lat) * yScale
                val len2 = abx * abx + aby * aby
                val t = if (len2 < 1e-12) 0.0 else ((ax * abx + ay * aby) / len2).coerceIn(0.0, 1.0)
                val along = track.distanceAt(i) + t * (track.distanceAt(i + 1) - track.distanceAt(i))
                val projLat = a.lat + (b.lat - a.lat) * t
                val projLon = a.lon + (b.lon - a.lon) * t
                best = SnapResult(i, along, d, projLat to projLon)
            }
        }
        segmentIndex = best.seg
        return best
    }
}

private fun TrackPoint.toPair(): Pair<Double, Double> = lat to lon