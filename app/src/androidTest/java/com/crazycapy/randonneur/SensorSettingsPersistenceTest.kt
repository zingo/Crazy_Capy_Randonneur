/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crazycapy.randonneur.state.RideStore
import com.crazycapy.randonneur.state.RouteStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SensorSettingsPersistenceTest {

    @Test
    fun sensorIntervalsRoundTripAndRejectUnsupportedValues() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = File(context.filesDir, "routes/settings.txt")
        val backup = settings.takeIf { it.exists() }?.readText()
        try {
            RideStore.hrRecordIntervalSec = 5
            RideStore.cadenceRecordIntervalSec = 10
            RideStore.powerRecordIntervalSec = 1
            RouteStore.saveSettings(context)

            RideStore.hrRecordIntervalSec = 2
            RideStore.cadenceRecordIntervalSec = 2
            RideStore.powerRecordIntervalSec = 2
            RouteStore.loadSettings(context)
            assertEquals(5, RideStore.hrRecordIntervalSec)
            assertEquals(10, RideStore.cadenceRecordIntervalSec)
            assertEquals(1, RideStore.powerRecordIntervalSec)

            settings.writeText(
                settings.readText().replace("hrRecordIntervalSec=5", "hrRecordIntervalSec=3"),
            )
            RouteStore.loadSettings(context)
            assertEquals(2, RideStore.hrRecordIntervalSec)
        } finally {
            if (backup != null) settings.writeText(backup) else settings.delete()
            RouteStore.loadSettings(context)
        }
    }
}
