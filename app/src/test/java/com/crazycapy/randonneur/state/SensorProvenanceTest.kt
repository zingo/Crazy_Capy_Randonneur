/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import com.crazycapy.randonneur.coros.CorosEnrichment
import com.crazycapy.randonneur.coros.CorosMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SensorProvenanceTest {

    private val coros = CorosEnrichment(
        activityId = "a",
        activityName = "Ride",
        activityDate = "2026-11-29",
        activityStartSec = 1000,
        activityEndSec = 4000,
        overlapSec = 2800,
        avgCadence = 88,
        maxCadence = 104,
        avgPowerW = 240,
        maxPowerW = 520,
        syncedAtMs = 5000,
    )

    @Test
    fun listsAppSensorsPlusCorosOnlyWhenItContributed() {
        val metrics = CorosMerge.merge(
            appHr = emptyList(),
            appElevationGainM = null,
            appCalories = null,
            enrichment = coros,
        )
        val provenance = SensorProvenance.from(
            hasHr = true,
            hasCadence = true,
            hasPower = true,
            metrics = metrics,
        )

        assertEquals(listOf("BLE HR", "BLE cadence", "BLE power", "COROS"), provenance.labels())
        assertEquals("HR · CAD · PWR · COROS", provenance.compact())
    }

    @Test
    fun omitsCorosWhenAppDataAlreadyCoversEverything() {
        val metrics = CorosMerge.merge(
            appHr = listOf(120),
            appElevationGainM = 500.0,
            appCalories = 700.0,
            enrichment = coros,
            appCadence = listOf(85),
            appPowerW = listOf(210),
        )
        val provenance = SensorProvenance.from(
            hasHr = true,
            hasCadence = true,
            hasPower = true,
            metrics = metrics,
        )

        assertEquals(listOf("BLE HR", "BLE cadence", "BLE power"), provenance.labels())
        assertNull(SensorProvenance().summary())
    }

    @Test
    fun showsOnlyCorosWhenTheAppRecordedNoSensors() {
        val metrics = CorosMerge.merge(
            appHr = emptyList(),
            appElevationGainM = null,
            appCalories = null,
            enrichment = coros,
        )
        val provenance = SensorProvenance.from(
            hasHr = false,
            hasCadence = false,
            hasPower = false,
            metrics = metrics,
        )

        assertEquals(listOf("COROS"), provenance.labels())
        assertEquals("COROS", provenance.summary())
    }
}
