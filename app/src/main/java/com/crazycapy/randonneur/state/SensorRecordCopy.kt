/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

/** Shared wording for sensor recording so Settings and ride views agree. */
object SensorRecordCopy {

    fun settingsModeLine(mode: SensorRecording.Mode): String = when (mode) {
        SensorRecording.Mode.OFF ->
            "Recording off · live values may still show, but nothing is scanned or saved"
        SensorRecording.Mode.SAME_AS_GPS ->
            "Recording on · follows the GPS update rate and saves sidecar samples"
        else ->
            "Recording on · HR/cadence/power samples saved every ${mode.seconds} s"
    }

    fun rideLine(
        provenance: SensorProvenance,
        hasSidecar: Boolean,
        sampleCount: Int,
    ): String = when {
        hasSidecar && sampleCount > 0 -> "$sampleCount sensor samples recorded"
        provenance.hasAppSensors() -> "Sensor tags in GPX · no sidecar"
        else -> "Sensors not recorded"
    }
}
