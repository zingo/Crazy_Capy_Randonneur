/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePackDedupeTest {

    @Test
    fun changedGeometryIsStaleForSameRouteAndStrategyAcrossThemes() {
        val packs = listOf(
            OfflinePackIdentity(1L, "route-a", "oldhash", OfflineDetailStrategy.STANDARD),
            OfflinePackIdentity(2L, "route-a", "oldhash", OfflineDetailStrategy.STANDARD),
            OfflinePackIdentity(3L, "route-a", "newhash", OfflineDetailStrategy.STANDARD),
        )
        assertEquals(
            setOf(1L, 2L),
            OfflinePackDedupe.staleForReplacement(
                packs,
                "route-a",
                "newhash",
                OfflineDetailStrategy.STANDARD,
            ),
        )
    }

    @Test
    fun otherRoutesAndStrategiesAreKept() {
        val packs = listOf(
            OfflinePackIdentity(1L, "route-b", "oldhash", OfflineDetailStrategy.STANDARD),
            OfflinePackIdentity(2L, "route-a", "oldhash", OfflineDetailStrategy.TURN_FOCUSED),
            OfflinePackIdentity(3L, "route-a", "oldhash", OfflineDetailStrategy.STANDARD),
        )
        assertEquals(
            setOf(3L),
            OfflinePackDedupe.staleForReplacement(
                packs,
                "route-a",
                "newhash",
                OfflineDetailStrategy.STANDARD,
            ),
        )
    }

    @Test
    fun packsWithoutTrackHashAreNeverStale() {
        val packs = listOf(
            OfflinePackIdentity(1L, "route-a", null, OfflineDetailStrategy.STANDARD),
        )
        assertTrue(
            OfflinePackDedupe.staleForReplacement(
                packs,
                "route-a",
                "newhash",
                OfflineDetailStrategy.STANDARD,
            ).isEmpty(),
        )
    }
}
