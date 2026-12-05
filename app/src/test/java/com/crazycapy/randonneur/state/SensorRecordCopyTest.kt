/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorRecordCopyTest {

    @Test
    fun offModeSaysLiveValuesMayShowButNothingIsSaved() {
        val line = SensorRecordCopy.settingsModeLine(SensorRecording.Mode.OFF)
        assertTrue(line.contains("Recording off"))
        assertTrue(line.contains("live values may still show"))
        assertTrue(line.contains("nothing is scanned or saved"))
    }

    @Test
    fun recordingModesNameTheirInterval() {
        assertTrue(SensorRecordCopy.settingsModeLine(SensorRecording.Mode.SEC_5).contains("5 s"))
        assertTrue(SensorRecordCopy.settingsModeLine(SensorRecording.Mode.SAME_AS_GPS).contains("GPS"))
    }

    @Test
    fun rideLineReportsSidecarCountGpxFallbackAndOff() {
        val none = SensorProvenance()
        assertEquals(
            "Sensors not recorded",
            SensorRecordCopy.rideLine(none, hasSidecar = false, sampleCount = 0),
        )
        assertEquals(
            "42 sensor samples recorded",
            SensorRecordCopy.rideLine(none, hasSidecar = true, sampleCount = 42),
        )
        assertEquals(
            "Sensor tags in GPX · no sidecar",
            SensorRecordCopy.rideLine(
                SensorProvenance(appHr = true),
                hasSidecar = false,
                sampleCount = 0,
            ),
        )
        assertEquals(
            "Sensors not recorded",
            SensorRecordCopy.rideLine(
                SensorProvenance(coros = true),
                hasSidecar = false,
                sampleCount = 0,
            ),
        )
    }
}
