/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackToRouteTest {

    @Test
    fun arrowAndWordFollowAbsoluteCompass() {
        assertEquals("↑", BackToRoute.arrow(0.0))
        assertEquals("↗", BackToRoute.arrow(45.0))
        assertEquals("→", BackToRoute.arrow(90.0))
        assertEquals("↘", BackToRoute.arrow(135.0))
        assertEquals("↓", BackToRoute.arrow(180.0))
        assertEquals("↙", BackToRoute.arrow(225.0))
        assertEquals("←", BackToRoute.arrow(270.0))
        assertEquals("↖", BackToRoute.arrow(315.0))

        assertEquals("north", BackToRoute.directionWord(0.0))
        assertEquals("east", BackToRoute.directionWord(90.0))
        assertEquals("west", BackToRoute.directionWord(270.0))
        assertEquals("south", BackToRoute.directionWord(180.0))
        assertEquals("north-west", BackToRoute.directionWord(315.0))
    }

    @Test
    fun arrowAndWordWrapAcrossNorth() {
        assertEquals("↑", BackToRoute.arrow(-1.0))
        assertEquals("↑", BackToRoute.arrow(359.0))
        assertEquals("north-west", BackToRoute.directionWord(-45.0))
        assertEquals("east", BackToRoute.directionWord(450.0))
    }

    @Test
    fun firstFixPromptsThenUnchangedDistanceStaysQuiet() {
        val t = OffRouteTracker(rearmM = 20.0, rearmFraction = 0.2, minFixesBetween = 3)
        assertEquals(OffRoutePrompt.FIRST, t.onOffRouteFix(120.0))
        repeat(10) { assertEquals(OffRoutePrompt.NONE, t.onOffRouteFix(120.0)) }
        assertTrue(t.isTracking)
    }

    @Test
    fun rearmsOnlyAfterMeaningfulProgressAndCooldown() {
        val t = OffRouteTracker(rearmM = 20.0, rearmFraction = 0.2, minFixesBetween = 3)
        assertEquals(OffRoutePrompt.FIRST, t.onOffRouteFix(120.0))
        // Small improvement and too soon: still quiet.
        assertEquals(OffRoutePrompt.NONE, t.onOffRouteFix(110.0))
        assertEquals(OffRoutePrompt.NONE, t.onOffRouteFix(105.0))
        // 25 m closer and the min fix gap has elapsed: one progress prompt.
        assertEquals(OffRoutePrompt.REARMED, t.onOffRouteFix(95.0))
        // It must make fresh progress before speaking again.
        assertEquals(OffRoutePrompt.NONE, t.onOffRouteFix(85.0))
        assertEquals(OffRoutePrompt.NONE, t.onOffRouteFix(84.0))
    }

    @Test
    fun movingAwayFromRouteDoesNotRearm() {
        val t = OffRouteTracker(rearmM = 20.0, rearmFraction = 0.2, minFixesBetween = 3)
        assertEquals(OffRoutePrompt.FIRST, t.onOffRouteFix(100.0))
        repeat(8) { assertEquals(OffRoutePrompt.NONE, t.onOffRouteFix(300.0)) }
    }

    @Test
    fun backOnRouteResetsForImmediateNextDeparture() {
        val t = OffRouteTracker()
        assertEquals(OffRoutePrompt.FIRST, t.onOffRouteFix(100.0))
        t.onBackOnRoute()
        assertFalse(t.isTracking)
        assertEquals(OffRoutePrompt.FIRST, t.onOffRouteFix(90.0))
    }
}
