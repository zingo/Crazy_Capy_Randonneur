/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorRecordingTest {

    @Test
    fun defaultsToTwoSecondsAndExposesEveryOption() {
        assertEquals(SensorRecording.Mode.SEC_2, SensorRecording.DEFAULT_MODE)
        assertEquals(2, SensorRecording.DEFAULT_INTERVAL_SEC)
        assertEquals(
            listOf(
                SensorRecording.Mode.SEC_1,
                SensorRecording.Mode.SEC_2,
                SensorRecording.Mode.SEC_5,
                SensorRecording.Mode.SEC_10,
                SensorRecording.Mode.SAME_AS_GPS,
                SensorRecording.Mode.OFF,
            ),
            SensorRecording.MODES,
        )
        assertEquals(listOf(1, 2, 5, 10), SensorRecording.FIXED_INTERVALS_SEC)
    }

    @Test
    fun persistedModesRoundTripAndUnknownValuesFallBackToTheDefault() {
        assertEquals(SensorRecording.Mode.SEC_2, SensorRecording.parseMode(null))
        assertEquals(SensorRecording.Mode.SEC_2, SensorRecording.parseMode(""))
        assertEquals(SensorRecording.Mode.SEC_2, SensorRecording.parseMode("3"))
        assertEquals(SensorRecording.Mode.SEC_2, SensorRecording.parseMode("banana"))
        SensorRecording.MODES.forEach { mode ->
            assertEquals(mode, SensorRecording.parseMode(mode.persisted))
            assertEquals(mode, SensorRecording.parseMode(" ${mode.persisted.uppercase()} "))
        }
        assertEquals(SensorRecording.Mode.SEC_5, SensorRecording.fromIntervalSec(5))
        assertEquals(SensorRecording.Mode.SEC_2, SensorRecording.fromIntervalSec(3))
        assertEquals(SensorRecording.Mode.SEC_2, SensorRecording.fromIntervalSec(null))
    }

    @Test
    fun fixedModesIgnoreGpsButSameAsGpsResolvesDynamically() {
        val fixed = listOf(
            SensorRecording.Mode.SEC_1 to 1,
            SensorRecording.Mode.SEC_2 to 2,
            SensorRecording.Mode.SEC_5 to 5,
            SensorRecording.Mode.SEC_10 to 10,
        )
        fixed.forEach { (mode, seconds) ->
            assertEquals(seconds, SensorRecording.effectiveIntervalSec(mode, 1))
            assertEquals(seconds, SensorRecording.effectiveIntervalSec(mode, 3))
            assertEquals(seconds, SensorRecording.effectiveIntervalSec(mode, 5))
        }

        assertEquals(1, SensorRecording.effectiveIntervalSec(SensorRecording.Mode.SAME_AS_GPS, 1))
        assertEquals(3, SensorRecording.effectiveIntervalSec(SensorRecording.Mode.SAME_AS_GPS, 3))
        assertEquals(5, SensorRecording.effectiveIntervalSec(SensorRecording.Mode.SAME_AS_GPS, 5))
        assertEquals(1, SensorRecording.effectiveIntervalSec(SensorRecording.Mode.SAME_AS_GPS, 0))
    }

    @Test
    fun offModeHasNoIntervalAndIsDisabled() {
        assertNull(SensorRecording.effectiveIntervalSec(SensorRecording.Mode.OFF, 3))
        assertFalse(SensorRecording.isEnabled(SensorRecording.Mode.OFF))
        SensorRecording.MODES.filterNot { it == SensorRecording.Mode.OFF }.forEach {
            assertTrue(SensorRecording.isEnabled(it))
        }
    }

    @Test
    fun recorderSamplesOnlyAfterTheSharedInterval() {
        val recorder = SensorRecording.Recorder(2, startElapsedMs = 0, skipUnchanged = false)
        assertNull(recorder.tick(1_999, 1_999, 120, 80, 200))
        assertEquals(2_000L, recorder.tick(2_000, 2_000, 120, 80, 200)?.timeMs)
        assertEquals(4_000L, recorder.tick(4_000, 4_000, 121, 81, 201)?.timeMs)
        assertEquals(6_000L, recorder.tick(6_000, 6_000, 122, 82, 202)?.timeMs)

        val delayed = SensorRecording.Recorder(2, startElapsedMs = 0, skipUnchanged = false)
        assertEquals(7_000L, delayed.tick(7_000, 7_000, 120, 80, 200)?.timeMs)
        assertNull(delayed.tick(7_999, 7_999, 120, 80, 200))
        assertEquals(9_000L, delayed.tick(9_000, 9_000, 120, 80, 200)?.timeMs)
    }

    @Test
    fun recorderFollowsAnIntervalChangeAtRuntime() {
        val recorder = SensorRecording.Recorder(2, startElapsedMs = 0, skipUnchanged = false)
        assertEquals(2_000L, recorder.tick(2_000, 2_000, 120, 80, 200)?.timeMs)

        recorder.setIntervalSec(3_000, 5)
        assertNull(recorder.tick(7_999, 7_999, 121, 81, 201))
        assertEquals(8_000L, recorder.tick(8_000, 8_000, 121, 81, 201)?.timeMs)

        recorder.setIntervalSec(9_000, 1)
        assertNull(recorder.tick(9_999, 9_999, 122, 82, 202))
        assertEquals(10_000L, recorder.tick(10_000, 10_000, 122, 82, 202)?.timeMs)
    }

    @Test
    fun sameAsGpsKeepsTheThreeSecondGpsRate() {
        val recorder = SensorRecording.Recorder(3, startElapsedMs = 0, skipUnchanged = false)
        assertNull(recorder.tick(2_999, 2_999, 120, 80, 200))
        assertEquals(3_000L, recorder.tick(3_000, 3_000, 120, 80, 200)?.timeMs)
        assertEquals(6_000L, recorder.tick(6_000, 6_000, 121, 81, 201)?.timeMs)

        val dynamic = SensorRecording.Recorder(5, startElapsedMs = 0, skipUnchanged = false)
        dynamic.setIntervalSec(0, 3)
        assertEquals(3_000L, dynamic.tick(3_000, 3_000, 120, 80, 200)?.timeMs)
    }

    @Test
    fun unchangedValuesAreSkippedButDropoutsAndChangesAreWritten() {
        val recorder = SensorRecording.Recorder(2, startElapsedMs = 0)
        assertNull(recorder.tick(1_999, 1_999, 120, 80, 200))

        val first = recorder.tick(2_000, 2_000, 120, 80, 200)
        assertNotNull(first)
        assertEquals(1, recorder.sampleCount)

        assertNull(recorder.tick(4_000, 4_000, 120, 80, 200))
        assertEquals(1, recorder.sampleCount)

        assertNotNull(recorder.tick(6_000, 6_000, 121, 80, 200))
        assertEquals(2, recorder.sampleCount)

        val dropout = recorder.tick(10_000, 10_000, null, null, null)
        assertNotNull(dropout)
        assertEquals(SensorRecording.SensorSample(10_000), dropout)
        assertNull(recorder.tick(12_000, 12_000, null, null, null))
        assertEquals(3, recorder.sampleCount)
    }

    @Test
    fun pauseResumeAndStopNeverRecordIdleTime() {
        val recorder = SensorRecording.Recorder(2, startElapsedMs = 0)
        recorder.pause()
        assertNull(recorder.tick(5_000, 5_000, 120, 80, 200))

        recorder.resume(5_000)
        assertNull(recorder.tick(6_999, 6_999, 120, 80, 200))
        assertNotNull(recorder.tick(7_000, 7_000, 120, 80, 200))

        recorder.stop()
        assertNull(recorder.tick(9_000, 9_000, 121, 81, 201))
        assertNull(recorder.tick(11_000, 11_000, 122, 82, 202))
    }

    @Test
    fun serializeAndDecodeSidecarWithHeaderBlankAndUnknownLines() {
        val samples = listOf(
            SensorRecording.SensorSample(1_000, 120, null, 200),
            SensorRecording.SensorSample(2_000),
            SensorRecording.SensorSample(3_000, null, 84, null),
        )
        val text = SensorRecording.encode(samples)
        assertTrue(text.startsWith(SensorRecording.HEADER))
        assertEquals(samples, SensorRecording.decode(text))
    }

    @Test
    fun headerlessAndMalformedRowsStillParseForBackCompat() {
        val text = "\uFEFF1000,120,80,200,ignored\n\n# note\nbad\n2000,,,\n"
        assertEquals(
            listOf(
                SensorRecording.SensorSample(1_000, 120, 80, 200),
                SensorRecording.SensorSample(2_000),
            ),
            SensorRecording.decode(text),
        )
        assertTrue(SensorRecording.decode("").isEmpty())
    }
}
