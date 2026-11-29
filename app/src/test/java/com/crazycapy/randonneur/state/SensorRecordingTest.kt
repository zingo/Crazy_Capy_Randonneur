/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorRecordingTest {

    @Test
    fun intervalsAreSanitizedAndDefaultToTwoSeconds() {
        assertEquals(2, SensorRecording.DEFAULT_INTERVAL_SEC)
        assertTrue(SensorRecording.INTERVALS_SEC.containsAll(listOf(1, 2, 5, 10)))
        assertEquals(1, SensorRecording.sanitizeIntervalSec(1))
        assertEquals(10, SensorRecording.sanitizeIntervalSec(10))
        assertEquals(2, SensorRecording.sanitizeIntervalSec(3))
        assertEquals(2, SensorRecording.sanitizeIntervalSec(0))
        assertEquals(2, SensorRecording.sanitizeIntervalSec(null))
    }

    @Test
    fun samplesOnlyAfterEachIntervalAndDelayedTicksSkipToTheNextSlot() {
        val recorder = SensorRecording.Recorder(2, 2, 2, startElapsedMs = 0, skipUnchanged = false)
        assertNull(recorder.tick(1_999, 1_999, 120, 80, 200))
        assertEquals(2_000L, recorder.tick(2_000, 2_000, 120, 80, 200)?.timeMs)
        assertEquals(4_000L, recorder.tick(4_000, 4_000, 121, 81, 201)?.timeMs)
        assertEquals(6_000L, recorder.tick(6_000, 6_000, 122, 82, 202)?.timeMs)

        val delayed = SensorRecording.Recorder(2, 2, 2, startElapsedMs = 0, skipUnchanged = false)
        assertEquals(7_000L, delayed.tick(7_000, 7_000, 120, 80, 200)?.timeMs)
        assertNull(delayed.tick(7_999, 7_999, 120, 80, 200))
        assertEquals(9_000L, delayed.tick(9_000, 9_000, 120, 80, 200)?.timeMs)
    }

    @Test
    fun channelsKeepIndependentIntervalsAndShareOneTick() {
        val recorder = SensorRecording.Recorder(
            hrIntervalSec = 1,
            cadenceIntervalSec = 5,
            powerIntervalSec = 10,
            startElapsedMs = 0,
            skipUnchanged = false,
        )
        assertEquals(1_000L, recorder.tick(1_000, 1_000, 100, 80, 200)?.timeMs)
        assertEquals(2_000L, recorder.tick(2_000, 2_000, 100, 80, 200)?.timeMs)
        assertEquals(5_000L, recorder.tick(5_000, 5_000, 100, 80, 200)?.timeMs)
        assertEquals(10_000L, recorder.tick(10_000, 10_000, 100, 80, 200)?.timeMs)
        assertEquals(4, recorder.sampleCount)
    }

    @Test
    fun unchangedValuesAreSkippedButDropoutsAndChangesAreWritten() {
        val recorder = SensorRecording.Recorder(2, 2, 2, startElapsedMs = 0)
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
        val recorder = SensorRecording.Recorder(2, 2, 2, startElapsedMs = 0)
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
