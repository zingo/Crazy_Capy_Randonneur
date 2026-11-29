/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * BackToRoute — off-route return guidance, pure and unit-testable.
 *
 *   absolute bearing  |  arrow/direction word  |  prompt re-arm policy
 *
 * The map is always north-up, so the return arrow is an absolute bearing to the
 * nearest point on the route (0 = north, 90 = east). Prompting is gated so the
 * rider hears the first warning, then only hears another once they have made
 * meaningful progress toward the route.
 */
package com.crazycapy.randonneur.nav

import kotlin.math.max

/** What the engine should emit for an off-route fix. */
enum class OffRoutePrompt {
    NONE,
    FIRST,
    REARMED,
}

/**
 * Hysteresis-free prompt policy for the off-route state: the [NavEngine] owns
 * the enter/leave thresholds, this only decides when to speak again. A prompt
 * re-arms only after the rider has closed at least [rearmM] (or [rearmFraction]
 * of the previous distance) and [minFixesBetween] fixes have elapsed since the
 * last prompt. Staying put or drifting does not produce repeats.
 */
class OffRouteTracker(
    private val rearmM: Double = 25.0,
    private val rearmFraction: Double = 0.2,
    private val minFixesBetween: Int = 3,
) {
    private var lastPromptDistanceM = Double.MAX_VALUE
    private var fixesSincePrompt = 0
    private var tracking = false

    val isTracking: Boolean
        get() = tracking

    /** Last distance at which guidance was spoken, for diagnostics/tests. */
    val lastPromptDistance: Double
        get() = lastPromptDistanceM

    fun reset() {
        lastPromptDistanceM = Double.MAX_VALUE
        fixesSincePrompt = 0
        tracking = false
    }

    /** Feed one fix while off the route. Returns whether to prompt. */
    fun onOffRouteFix(distanceM: Double): OffRoutePrompt {
        if (!tracking) {
            tracking = true
            lastPromptDistanceM = distanceM
            fixesSincePrompt = 0
            return OffRoutePrompt.FIRST
        }
        fixesSincePrompt++
        val meaningful = max(rearmM, lastPromptDistanceM * rearmFraction)
        val closer = distanceM <= lastPromptDistanceM - meaningful
        if (closer && fixesSincePrompt >= minFixesBetween) {
            lastPromptDistanceM = distanceM
            fixesSincePrompt = 0
            return OffRoutePrompt.REARMED
        }
        return OffRoutePrompt.NONE
    }

    /** Rider is back on the route; the next departure prompts immediately. */
    fun onBackOnRoute() {
        reset()
    }
}

/** Absolute return-bearing helpers for the north-up map and spoken cue. */
object BackToRoute {

    /** A single arrow glyph for an 8-way absolute bearing (0 = north, 90 = east). */
    fun arrow(bearingDeg: Double): String {
        return when (sector(bearingDeg)) {
            0 -> "↑"
            1 -> "↗"
            2 -> "→"
            3 -> "↘"
            4 -> "↓"
            5 -> "↙"
            6 -> "←"
            else -> "↖"
        }
    }

    /** Spoken compass word matching [arrow]. */
    fun directionWord(bearingDeg: Double): String {
        return when (sector(bearingDeg)) {
            0 -> "north"
            1 -> "north-east"
            2 -> "east"
            3 -> "south-east"
            4 -> "south"
            5 -> "south-west"
            6 -> "west"
            else -> "north-west"
        }
    }

    /** 0 = north, 1 = north-east, 2 = east, ... 4 = south, ... 7 = north-west. */
    private fun sector(bearingDeg: Double): Int {
        val compass = ((bearingDeg % 360.0) + 360.0) % 360.0
        return Math.floor((compass + 22.5) / 45.0).toInt() % 8
    }
}
