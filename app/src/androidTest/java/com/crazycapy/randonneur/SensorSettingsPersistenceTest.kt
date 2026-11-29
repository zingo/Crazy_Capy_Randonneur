/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crazycapy.randonneur.state.RideStore
import com.crazycapy.randonneur.state.RouteStore
import com.crazycapy.randonneur.state.SensorRecording
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SensorSettingsPersistenceTest {

    @Test
    fun sensorRecordingModeRoundTripsAndMigratesLegacyKeys() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = File(context.filesDir, "routes/settings.txt")
        val backup = settings.takeIf { it.exists() }?.readText()
        try {
            RideStore.sensorRecordMode = SensorRecording.Mode.SEC_10
            RouteStore.saveSettings(context)
            assertTrue(settings.readText().contains("sensorRecordMode=10"))
            assertTrue(!settings.readText().contains("hrRecordIntervalSec"))

            RideStore.sensorRecordMode = SensorRecording.Mode.SEC_2
            RouteStore.loadSettings(context)
            assertEquals(SensorRecording.Mode.SEC_10, RideStore.sensorRecordMode)

            RideStore.sensorRecordMode = SensorRecording.Mode.OFF
            RouteStore.saveSettings(context)
            RideStore.sensorRecordMode = SensorRecording.Mode.SEC_2
            RouteStore.loadSettings(context)
            assertEquals(SensorRecording.Mode.OFF, RideStore.sensorRecordMode)

            settings.writeText(
                settings.readText().replace("sensorRecordMode=off", "sensorRecordMode=banana"),
            )
            RouteStore.loadSettings(context)
            assertEquals(SensorRecording.Mode.SEC_2, RideStore.sensorRecordMode)

            settings.writeText(
                settings.readText()
                    .replace("sensorRecordMode=banana", "hrRecordIntervalSec=5"),
            )
            RideStore.sensorRecordMode = SensorRecording.Mode.SEC_2
            RouteStore.loadSettings(context)
            assertEquals(SensorRecording.Mode.SEC_5, RideStore.sensorRecordMode)
        } finally {
            if (backup != null) settings.writeText(backup) else settings.delete()
            RouteStore.loadSettings(context)
        }
    }
}
