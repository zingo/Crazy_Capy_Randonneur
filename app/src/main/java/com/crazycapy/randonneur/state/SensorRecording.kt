/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

object SensorRecording {

    val INTERVALS_SEC = listOf(1, 2, 5, 10)
    const val DEFAULT_INTERVAL_SEC = 2
    const val HEADER = "time_ms,hr,cadence,power"

    fun sanitizeIntervalSec(value: Int?): Int =
        value?.takeIf { it in INTERVALS_SEC } ?: DEFAULT_INTERVAL_SEC

    data class SensorSample(
        val timeMs: Long,
        val hr: Int? = null,
        val cadence: Int? = null,
        val power: Int? = null,
    ) {
        fun hasValues(): Boolean = hr != null || cadence != null || power != null

        fun encodeLine(): String = listOf(
            timeMs.toString(),
            hr?.toString().orEmpty(),
            cadence?.toString().orEmpty(),
            power?.toString().orEmpty(),
        ).joinToString(",")
    }

    fun decodeLine(line: String): SensorSample? {
        val clean = line.removePrefix("\uFEFF").trim()
        if (clean.isEmpty() || clean.startsWith("#")) return null
        if (clean.startsWith("time", ignoreCase = true)) return null
        val parts = clean.split(',')
        val timeMs = parts.getOrNull(0)?.trim()?.toLongOrNull() ?: return null
        return SensorSample(
            timeMs = timeMs,
            hr = parts.getOrNull(1)?.trim()?.toIntOrNull(),
            cadence = parts.getOrNull(2)?.trim()?.toIntOrNull(),
            power = parts.getOrNull(3)?.trim()?.toIntOrNull(),
        )
    }

    fun encode(samples: List<SensorSample>): String = buildString {
        append(HEADER).append('\n')
        samples.forEach { append(it.encodeLine()).append('\n') }
    }

    fun decode(text: String): List<SensorSample> =
        text.lineSequence().mapNotNull(::decodeLine).toList()

    class Recorder(
        hrIntervalSec: Int = DEFAULT_INTERVAL_SEC,
        cadenceIntervalSec: Int = DEFAULT_INTERVAL_SEC,
        powerIntervalSec: Int = DEFAULT_INTERVAL_SEC,
        startElapsedMs: Long,
        private val skipUnchanged: Boolean = true,
    ) {
        private val hrStepMs = sanitizeIntervalSec(hrIntervalSec) * 1000L
        private val cadenceStepMs = sanitizeIntervalSec(cadenceIntervalSec) * 1000L
        private val powerStepMs = sanitizeIntervalSec(powerIntervalSec) * 1000L

        private var nextHrMs = startElapsedMs + hrStepMs
        private var nextCadenceMs = startElapsedMs + cadenceStepMs
        private var nextPowerMs = startElapsedMs + powerStepMs
        private var lastWritten: SensorSample? = null
        private var paused = false
        private var stopped = false

        var sampleCount: Int = 0
            private set

        fun pause() {
            paused = true
        }

        fun resume(nowElapsedMs: Long) {
            paused = false
            resetSchedule(nowElapsedMs)
        }

        fun stop() {
            stopped = true
        }

        fun resetSchedule(nowElapsedMs: Long) {
            nextHrMs = nowElapsedMs + hrStepMs
            nextCadenceMs = nowElapsedMs + cadenceStepMs
            nextPowerMs = nowElapsedMs + powerStepMs
        }

        fun tick(
            nowElapsedMs: Long,
            wallNowMs: Long,
            hr: Int?,
            cadence: Int?,
            power: Int?,
        ): SensorSample? {
            if (stopped || paused) return null
            val hrDue = nowElapsedMs >= nextHrMs
            val cadenceDue = nowElapsedMs >= nextCadenceMs
            val powerDue = nowElapsedMs >= nextPowerMs
            if (!hrDue && !cadenceDue && !powerDue) return null
            if (hrDue) nextHrMs = advance(nextHrMs, nowElapsedMs, hrStepMs)
            if (cadenceDue) nextCadenceMs = advance(nextCadenceMs, nowElapsedMs, cadenceStepMs)
            if (powerDue) nextPowerMs = advance(nextPowerMs, nowElapsedMs, powerStepMs)

            val sample = SensorSample(wallNowMs, hr, cadence, power)
            if (!sample.hasValues() && lastWritten?.hasValues() != true) return null
            val previous = lastWritten
            if (skipUnchanged && previous != null &&
                sample.hr == previous.hr &&
                sample.cadence == previous.cadence &&
                sample.power == previous.power
            ) {
                return null
            }
            lastWritten = sample
            sampleCount++
            return sample
        }

        private fun advance(next: Long, now: Long, stepMs: Long): Long {
            if (next > now) return next
            val missed = (now - next) / stepMs + 1
            return next + missed * stepMs
        }
    }
}
