/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RideChartDataTest {

    private fun gpxLines(): Sequence<String> = """
        <gpx>
          <trk><trkseg>
            <trkpt lat="55.0" lon="13.0">
              <ele>10</ele>
              <time>2026-01-01T00:00:00Z</time>
              <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>120</gpxtpx:hr><gpxtpx:cad>80</gpxtpx:cad><gpxtpx:power>200</gpxtpx:power></gpxtpx:TrackPointExtension></extensions>
            </trkpt>
            <trkpt lat="55.001" lon="13.0"><ele>12</ele><time>2026-01-01T00:00:05Z</time><extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>130</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions></trkpt>
          </trkseg></trk>
        </gpx>
    """.trimIndent().lineSequence()

    @Test
    fun streamsSingleAndMultiLineGpxPoints() {
        val series = RideChartData.parseGpx(gpxLines())
        assertEquals(2, series.size)
        assertEquals(10.0, series[0].eleM!!, 0.001)
        assertEquals(120, series[0].hr)
        assertEquals(80, series[0].cadence)
        assertEquals(200, series[0].powerWatts)
        assertEquals(12.0, series[1].eleM!!, 0.001)
        assertEquals(130, series[1].hr)
        assertTrue(series[1].speedKmh > 0.0)
        assertTrue(series[1].speedKmh <= 120.0)
    }

    @Test
    fun sensorStreamCountsRowsAndKeepsOnlyHeartRate() {
        val summary = RideChartData.parseSensors(
            sequenceOf(
                SensorRecording.HEADER,
                "1000,120,,200",
                "bad",
                "2000,,,",
                "3000,130,80",
            ),
        )
        assertEquals(3, summary.sampleCount)
        assertTrue(summary.hasSidecar)
        assertEquals(listOf(1_000L to 120, 3_000L to 130), summary.hrPoints)
    }

    @Test
    fun emptySidecarIsReportedAsAbsent() {
        val summary = RideChartData.parseSensors(emptySequence())
        assertEquals(0, summary.sampleCount)
        assertFalse(summary.hasSidecar)
        assertTrue(summary.hrPoints.isEmpty())
    }

    @Test
    fun oldRideFallsBackToGpxHrWhenNoSidecarExists() {
        val series = RideChartData.parseGpx(gpxLines())
        val detail = RideChartData.build(
            series,
            RideChartData.SensorSummary(0, false, emptyList()),
        )
        assertEquals(listOf(series[0].tMs to 120, series[1].tMs to 130), detail.hrPoints)
    }

    @Test
    fun sidecarHrWinsOverGpxHrWhenPresent() {
        val series = RideChartData.parseGpx(gpxLines())
        val detail = RideChartData.build(
            series,
            RideChartData.SensorSummary(
                sampleCount = 2,
                hasSidecar = true,
                hrPoints = listOf(1_000L to 150, 2_000L to 160),
            ),
        )
        assertEquals(listOf(1_000L to 150, 2_000L to 160), detail.hrPoints)
    }

    @Test
    fun decimateKeepsEndpointsAndRespectsTheCap() {
        val points = (1..1_000).toList()
        val reduced = RideChartData.decimate(points, 100)
        assertEquals(100, reduced.size)
        assertEquals(1, reduced.first())
        assertEquals(1_000, reduced.last())
        assertTrue(reduced.zipWithNext().all { (a, b) -> a < b })
    }
}
