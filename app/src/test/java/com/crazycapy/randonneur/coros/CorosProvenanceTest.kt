/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.coros

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CorosProvenanceTest {

    private fun enrichment() = CorosEnrichment(
        activityId = "a",
        activityName = "Ride",
        activityDate = "2026-11-29",
        activityStartSec = 1000,
        activityEndSec = 5000,
        overlapSec = 4000,
        avgHr = 150,
        maxHr = 180,
        avgCadence = 88,
        maxCadence = 104,
        avgPowerW = 240,
        maxPowerW = 500,
        trainingLoad = 110.0,
        calories = 800.0,
        elevationGainM = 700.0,
        syncedAtMs = 9000,
    )

    @Test
    fun separatesAppRecordedFromCorosFilledFields() {
        val metrics = CorosMerge.merge(
            appHr = listOf(100, 120),
            appElevationGainM = 500.0,
            appCalories = null,
            enrichment = enrichment(),
            appCadence = emptyList(),
            appPowerW = emptyList(),
        )
        val provenance = CorosProvenancePlanner.from(metrics, enrichment())

        assertTrue(provenance.appRecorded.any { it.contains("avg HR 110") })
        assertTrue(provenance.appRecorded.any { it.contains("elevation gain 500") })
        assertTrue(provenance.corosAdded.any { it.contains("avg cadence 88") })
        assertTrue(provenance.corosAdded.any { it.contains("training load 110") })
        assertTrue(provenance.corosAdded.any { it.contains("calories 800") })
        assertTrue(provenance.keptApp.contains("heart rate"))
        assertTrue(provenance.keptApp.contains("elevation"))
    }

    @Test
    fun appValuesWinAndAreListedAsKept() {
        val metrics = CorosMerge.merge(
            appHr = listOf(100, 120),
            appElevationGainM = 500.0,
            appCalories = 700.0,
            enrichment = enrichment(),
            appCadence = listOf(80, 90),
            appPowerW = listOf(200, 250),
        )
        val provenance = CorosProvenancePlanner.from(metrics, enrichment())

        assertTrue(provenance.keptApp.containsAll(listOf("heart rate", "cadence", "power", "calories", "elevation")))
        assertTrue(provenance.corosAdded.none { it.contains("avg HR") })
        assertTrue(provenance.corosAdded.none { it.contains("avg cadence") })
        assertTrue(provenance.corosAdded.any { it.contains("training load") })
    }
}
