/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

object SensorRecording {

    enum class Mode(val persisted: String, val label: String, val seconds: Int? = null) {
        SEC_1("1", "1 s", 1),
        SEC_2("2", "2 s", 2),
        SEC_5("5", "5 s", 5),
        SEC_10("10", "10 s", 10),
        SAME_AS_GPS("gps", "Same as GPS"),
        OFF("off", "Don't scan/save"),
        ;

        val isOff: Boolean get() = this == OFF
    }

    val FIXED_INTERVALS_SEC = listOf(1, 2, 5, 10)
    val MODES = listOf(
        Mode.SEC_1,
        Mode.SEC_2,
        Mode.SEC_5,
        Mode.SEC_10,
        Mode.SAME_AS_GPS,
        Mode.OFF,
    )
    val DEFAULT_MODE = Mode.SEC_2
    const val DEFAULT_INTERVAL_SEC = 2
    const val HEADER = "time_ms,hr,cadence,power"

    fun isEnabled(mode: Mode): Boolean = !mode.isOff

    fun parseMode(value: String?): Mode {
        val clean = value?.trim()?.lowercase()
        return MODES.firstOrNull { it.persisted == clean } ?: DEFAULT_MODE
    }

    fun fromIntervalSec(value: Int?): Mode =
        MODES.firstOrNull { it.seconds != null && it.seconds == value } ?: DEFAULT_MODE

    fun sanitizeIntervalSec(value: Int?): Int =
        value?.takeIf { it in FIXED_INTERVALS_SEC } ?: DEFAULT_INTERVAL_SEC

    fun effectiveIntervalSec(mode: Mode, gpsIntervalSec: Int): Int? = when (mode) {
        Mode.OFF -> null
        Mode.SAME_AS_GPS -> gpsIntervalSec.coerceAtLeast(1)
        else -> mode.seconds ?: DEFAULT_INTERVAL_SEC
    }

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
        intervalSec: Int = DEFAULT_INTERVAL_SEC,
        startElapsedMs: Long,
        private val skipUnchanged: Boolean = true,
    ) {
        private var stepMs = sanitizeIntervalSec(intervalSec) * 1000L
        private var nextMs = startElapsedMs + stepMs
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

        fun setIntervalSec(nowElapsedMs: Long, intervalSec: Int) {
            val newStepMs = sanitizeIntervalSec(intervalSec) * 1000L
            if (newStepMs == stepMs) return
            stepMs = newStepMs
            nextMs = nowElapsedMs + newStepMs
        }

        fun resetSchedule(nowElapsedMs: Long) {
            nextMs = nowElapsedMs + stepMs
        }

        fun tick(
            nowElapsedMs: Long,
            wallNowMs: Long,
            hr: Int?,
            cadence: Int?,
            power: Int?,
        ): SensorSample? {
            if (stopped || paused) return null
            if (nowElapsedMs < nextMs) return null
            nextMs = advance(nextMs, nowElapsedMs, stepMs)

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
