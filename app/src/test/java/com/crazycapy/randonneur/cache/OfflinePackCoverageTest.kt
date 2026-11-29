/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.cache

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflinePackCoverageTest {

    private fun pack(
        id: Long,
        routeId: String? = "route-a",
        trackHash: String? = "hash",
        strategy: OfflineDetailStrategy = OfflineDetailStrategy.STANDARD,
        tuning: OfflineTuning = OfflineTuning.DEFAULT,
        theme: String = "dark",
        status: OfflinePackStatus = OfflinePackStatus.COMPLETE,
        segmentIndex: Int = 0,
        segmentCount: Int = 2,
    ): OfflinePackInfo = OfflinePackInfo(
        id = id,
        routeName = "Route",
        routeId = routeId,
        trackHash = trackHash,
        style = "style-$theme",
        theme = theme,
        bytes = 1L,
        createdAt = 1L,
        status = status,
        completedBytes = 0L,
        completedResources = 0L,
        requiredResources = 0L,
        strategy = strategy,
        tuning = tuning,
        segmentIndex = segmentIndex,
        segmentCount = segmentCount,
    )

    private fun coverage(packs: List<OfflinePackInfo>, themes: Set<String> = setOf("dark")) =
        OfflinePackCoverage.calculate(
            packs,
            routeId = "route-a",
            trackHash = "hash",
            strategy = OfflineDetailStrategy.STANDARD,
            tuning = OfflineTuning.DEFAULT,
            themes = themes,
            segmentCount = 2,
        )

    @Test
    fun noPacksIsNone() {
        assertEquals(OfflineCoverageState.NONE, coverage(emptyList()).state)
    }

    @Test
    fun oneOfTwoSegmentsIsPartial() {
        val result = coverage(listOf(pack(1L, segmentIndex = 0)))
        assertEquals(OfflineCoverageState.PARTIAL, result.state)
        assertEquals(1, result.completeSegments)
        assertEquals(2, result.totalSegments)
    }

    @Test
    fun allSegmentsForEveryThemeIsReady() {
        val packs = listOf(
            pack(1L, theme = "dark", segmentIndex = 0),
            pack(2L, theme = "dark", segmentIndex = 1),
            pack(3L, theme = "light", segmentIndex = 0),
            pack(4L, theme = "light", segmentIndex = 1),
        )
        val result = coverage(packs, setOf("dark", "light"))
        assertEquals(OfflineCoverageState.READY, result.state)
        assertEquals(4, result.completeSegments)
    }

    @Test
    fun duplicateSegmentsDoNotCountTwice() {
        val result = coverage(
            listOf(
                pack(1L, segmentIndex = 0),
                pack(2L, segmentIndex = 0),
            ),
        )
        assertEquals(OfflineCoverageState.PARTIAL, result.state)
        assertEquals(1, result.completeSegments)
    }

    @Test
    fun incompleteAndStalePacksAreIgnored() {
        val packs = listOf(
            pack(1L, segmentIndex = 0),
            pack(2L, segmentIndex = 1, status = OfflinePackStatus.INCOMPLETE),
            pack(3L, segmentIndex = 1, tuning = OfflineTuning.DEFAULT.copy(segmentMeters = 5_000.0)),
            pack(4L, segmentIndex = 1, trackHash = "oldhash"),
            pack(5L, segmentIndex = 1, strategy = OfflineDetailStrategy.TURN_FOCUSED),
            pack(6L, segmentIndex = 1, theme = "light"),
        )
        val result = coverage(packs)
        assertEquals(OfflineCoverageState.PARTIAL, result.state)
        assertEquals(1, result.completeSegments)
    }
}
