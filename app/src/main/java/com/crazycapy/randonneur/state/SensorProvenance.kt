/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import com.crazycapy.randonneur.coros.MergedValue
import com.crazycapy.randonneur.coros.MetricSource
import com.crazycapy.randonneur.coros.RideMetrics

data class SensorProvenance(
    val appHr: Boolean = false,
    val appCadence: Boolean = false,
    val appPower: Boolean = false,
    val coros: Boolean = false,
) {
    fun labels(): List<String> = buildList {
        if (appHr) add("BLE HR")
        if (appCadence) add("BLE cadence")
        if (appPower) add("BLE power")
        if (coros) add("COROS")
    }

    fun hasAppSensors(): Boolean = appHr || appCadence || appPower

    fun summary(): String? = labels().takeIf { it.isNotEmpty() }?.joinToString(" · ")

    fun compact(): String? = buildList {
        if (appHr) add("HR")
        if (appCadence) add("CAD")
        if (appPower) add("PWR")
        if (coros) add("COROS")
    }.takeIf { it.isNotEmpty() }?.joinToString(" · ")

    companion object {
        fun from(
            hasHr: Boolean,
            hasCadence: Boolean,
            hasPower: Boolean,
            metrics: RideMetrics?,
        ): SensorProvenance = SensorProvenance(
            appHr = hasHr,
            appCadence = hasCadence,
            appPower = hasPower,
            coros = corosContributed(metrics),
        )

        fun corosContributed(metrics: RideMetrics?): Boolean {
            if (metrics == null) return false
            val values = listOf<MergedValue<*>?>(
                metrics.avgHr,
                metrics.maxHr,
                metrics.avgCadence,
                metrics.maxCadence,
                metrics.avgPowerW,
                metrics.maxPowerW,
                metrics.trainingLoad,
                metrics.aerobicTrainingEffect,
                metrics.anaerobicTrainingEffect,
                metrics.calories,
                metrics.elevationGainM,
            )
            return values.any { it?.source == MetricSource.COROS && it.value != null }
        }
    }
}
