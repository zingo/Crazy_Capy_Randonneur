/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.ble

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorAutoConnectPolicyTest {

    private val saved = SavedSensorLink("AA:BB:CC:DD:EE:FF", autoConnect = true)

    @Test
    fun reconnectsSavedSensorWhenEverythingIsReady() {
        assertTrue(
            SensorAutoConnectPolicy.shouldAttempt(
                saved,
                bluetoothOn = true,
                permissionGranted = true,
                alreadyActive = false,
            ),
        )
    }

    @Test
    fun doesNotFightExplicitDisconnect() {
        assertFalse(
            SensorAutoConnectPolicy.shouldAttempt(
                saved.copy(autoConnect = false),
                bluetoothOn = true,
                permissionGranted = true,
                alreadyActive = false,
            ),
        )
    }

    @Test
    fun skipsWithoutSavedAddressBluetoothOrPermission() {
        assertFalse(
            SensorAutoConnectPolicy.shouldAttempt(
                saved.copy(address = null),
                bluetoothOn = true,
                permissionGranted = true,
                alreadyActive = false,
            ),
        )
        assertFalse(
            SensorAutoConnectPolicy.shouldAttempt(
                saved.copy(address = " "),
                bluetoothOn = true,
                permissionGranted = true,
                alreadyActive = false,
            ),
        )
        assertFalse(
            SensorAutoConnectPolicy.shouldAttempt(
                saved,
                bluetoothOn = false,
                permissionGranted = true,
                alreadyActive = false,
            ),
        )
        assertFalse(
            SensorAutoConnectPolicy.shouldAttempt(
                saved,
                bluetoothOn = true,
                permissionGranted = false,
                alreadyActive = false,
            ),
        )
    }

    @Test
    fun doesNotDuplicateAnActiveLink() {
        assertFalse(
            SensorAutoConnectPolicy.shouldAttempt(
                saved,
                bluetoothOn = true,
                permissionGranted = true,
                alreadyActive = true,
            ),
        )
    }

    @Test
    fun offRecordingModeBlocksAutomaticScansAndReconnects() {
        assertFalse(
            SensorAutoConnectPolicy.shouldAttempt(
                saved,
                bluetoothOn = true,
                permissionGranted = true,
                alreadyActive = false,
                recordingEnabled = false,
            ),
        )
        assertFalse(
            SensorAutoConnectPolicy.retryAllowed(
                autoConnect = true,
                bluetoothOn = true,
                permissionGranted = true,
                appForeground = true,
                rideActive = true,
                recordingEnabled = false,
            ),
        )
    }

    @Test
    fun retriesWhileForegroundOrRiding() {
        assertTrue(
            SensorAutoConnectPolicy.retryAllowed(
                autoConnect = true,
                bluetoothOn = true,
                permissionGranted = true,
                appForeground = true,
                rideActive = false,
            ),
        )
        assertTrue(
            SensorAutoConnectPolicy.retryAllowed(
                autoConnect = true,
                bluetoothOn = true,
                permissionGranted = true,
                appForeground = false,
                rideActive = true,
            ),
        )
    }

    @Test
    fun stopsRetryingInBackgroundWithoutARide() {
        assertFalse(
            SensorAutoConnectPolicy.retryAllowed(
                autoConnect = true,
                bluetoothOn = true,
                permissionGranted = true,
                appForeground = false,
                rideActive = false,
            ),
        )
    }

    @Test
    fun stopsRetryingWhenAutoConnectBluetoothOrPermissionIsGone() {
        assertFalse(
            SensorAutoConnectPolicy.retryAllowed(
                autoConnect = false,
                bluetoothOn = true,
                permissionGranted = true,
                appForeground = true,
                rideActive = true,
            ),
        )
        assertFalse(
            SensorAutoConnectPolicy.retryAllowed(
                autoConnect = true,
                bluetoothOn = false,
                permissionGranted = true,
                appForeground = true,
                rideActive = true,
            ),
        )
        assertFalse(
            SensorAutoConnectPolicy.retryAllowed(
                autoConnect = true,
                bluetoothOn = true,
                permissionGranted = false,
                appForeground = true,
                rideActive = true,
            ),
        )
    }
}
