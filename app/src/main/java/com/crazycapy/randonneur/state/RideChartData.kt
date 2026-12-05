/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import com.crazycapy.randonneur.nav.Geo
import java.time.Instant
import kotlin.math.roundToInt

/**
 * Streaming parsers for ride-detail charts. Kept free of Android imports so
 * long rides can be loaded off the main thread and unit-tested directly.
 *
 * GPX/TCX files are read line by line instead of loading the whole text, and a
 * high-rate sensor sidecar is reduced to a sample count plus a bounded HR
 * series for the chart.
 */
object RideChartData {

    data class SeriesPoint(
        val tMs: Long,
        val lat: Double,
        val lon: Double,
        val eleM: Double?,
        val hr: Int?,
        val speedKmh: Double,
        val cadence: Int? = null,
        val powerWatts: Int? = null,
    )

    data class SensorSummary(
        val sampleCount: Int,
        val hasSidecar: Boolean,
        val hrPoints: List<Pair<Long, Int>>,
    )

    data class RideDetailData(
        val series: List<SeriesPoint>,
        val sensor: SensorSummary,
        val hrPoints: List<Pair<Long, Int>>,
    )

    const val MAX_HR_POINTS = 1200

    fun parseGpx(lines: Sequence<String>): List<SeriesPoint> {
        val out = ArrayList<SeriesPoint>()
        val block = StringBuilder()
        var inPoint = false
        var prevLat: Double? = null
        var prevLon: Double? = null
        var prevT: Long? = null

        fun parseBlock(text: String) {
            val open = trkptOpenRegex.find(text) ?: return
            val lat = open.groupValues[1].toDoubleOrNull() ?: return
            val lon = open.groupValues[2].toDoubleOrNull() ?: return
            val ele = eleRegex.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
            val t = timeRegex.find(text)?.groupValues?.get(1)
                ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                ?: return
            val hr = hrRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()
            val cadence = cadenceRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()
            val power = powerRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()
            var speed = 0.0
            val pl = prevLat
            val pn = prevLon
            val pt = prevT
            if (pl != null && pn != null && pt != null && t > pt) {
                speed = Geo.distanceMeters(pl, pn, lat, lon) / ((t - pt) / 1000.0) * 3.6
            }
            out.add(
                SeriesPoint(
                    tMs = t,
                    lat = lat,
                    lon = lon,
                    eleM = ele,
                    hr = hr,
                    speedKmh = speed.coerceIn(0.0, 120.0),
                    cadence = cadence,
                    powerWatts = power,
                ),
            )
            prevLat = lat
            prevLon = lon
            prevT = t
        }

        for (line in lines) {
            if (inPoint) {
                block.append('\n').append(line)
                if (line.contains("</trkpt>")) {
                    parseBlock(block.toString())
                    inPoint = false
                }
                continue
            }
            val start = line.indexOf("<trkpt")
            if (start < 0) continue
            val opening = line.substring(start)
            if (opening.contains("</trkpt>")) {
                parseBlock(opening)
            } else {
                block.setLength(0)
                block.append(opening)
                inPoint = true
            }
        }
        return out
    }

    fun parseSensors(lines: Sequence<String>): SensorSummary {
        var count = 0
        var hasSidecar = false
        val hr = ArrayList<Pair<Long, Int>>()
        for (line in lines) {
            hasSidecar = true
            val sample = SensorRecording.decodeLine(line) ?: continue
            count++
            sample.hr?.let { hr.add(sample.timeMs to it) }
        }
        return SensorSummary(
            sampleCount = count,
            hasSidecar = hasSidecar,
            hrPoints = decimate(hr, MAX_HR_POINTS),
        )
    }

    fun build(series: List<SeriesPoint>, sensor: SensorSummary): RideDetailData {
        val sidecarHr = sensor.hrPoints
        val hrPoints = sidecarHr.ifEmpty {
            series.mapNotNull { p -> p.hr?.let { p.tMs to it } }
        }
        return RideDetailData(series, sensor, hrPoints)
    }

    fun <T> decimate(items: List<T>, maxPoints: Int): List<T> {
        if (maxPoints < 2 || items.size <= maxPoints) return items
        val out = ArrayList<T>(maxPoints)
        val step = (items.size - 1).toDouble() / (maxPoints - 1)
        var lastIndex = -1
        for (i in 0 until maxPoints) {
            val index = (i * step).roundToInt().coerceIn(0, items.lastIndex)
            if (index != lastIndex) {
                out.add(items[index])
                lastIndex = index
            }
        }
        return out
    }

    private val trkptOpenRegex =
        Regex("<trkpt[^>]*lat=\"([^\"]+)\"[^>]*lon=\"([^\"]+)\"")
    private val eleRegex = Regex("<ele>([-0-9.]+)</ele>")
    private val timeRegex = Regex("<time>([^<]+)</time>")
    private val hrRegex = Regex("<gpxtpx:hr>(\\d+)</gpxtpx:hr>")
    private val cadenceRegex = Regex("<gpxtpx:cad>(\\d+)</gpxtpx:cad>")
    private val powerRegex = Regex("<gpxtpx:power>(\\d+)</gpxtpx:power>")
}
