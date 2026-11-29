/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.ble

data class SavedSensorLink(
    val address: String?,
    val autoConnect: Boolean,
)

object SensorAutoConnectPolicy {
    fun shouldAttempt(
        link: SavedSensorLink,
        bluetoothOn: Boolean,
        permissionGranted: Boolean,
        alreadyActive: Boolean,
        recordingEnabled: Boolean = true,
    ): Boolean =
        recordingEnabled &&
            !link.address.isNullOrBlank() &&
            link.autoConnect &&
            bluetoothOn &&
            permissionGranted &&
            !alreadyActive

    fun retryAllowed(
        autoConnect: Boolean,
        bluetoothOn: Boolean,
        permissionGranted: Boolean,
        appForeground: Boolean,
        rideActive: Boolean,
        recordingEnabled: Boolean = true,
    ): Boolean =
        recordingEnabled &&
            autoConnect && bluetoothOn && permissionGranted && (appForeground || rideActive)
}
