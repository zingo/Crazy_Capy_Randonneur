/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.ble

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.crazycapy.randonneur.state.RideStore

object BleSensorAutoConnect {
    private var registered = false
    private var appContext: Context? = null

    @Volatile
    private var foreground = false

    fun setForeground(value: Boolean) {
        foreground = value
    }

    fun isForeground(): Boolean = foreground

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (registered) return
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) {
                    appContext?.let(::reconnectSaved)
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
        }
    }

    fun reconnectSaved(context: Context) {
        val bluetoothOn = BleHrProvider.isBluetoothEnabled()
        val permitted = BleHrProvider.hasPermissions(context)
        reconnect(
            BleHrProvider,
            RideStore.hrDeviceAddress,
            RideStore.hrDeviceName,
            RideStore.hrAutoConnect,
            bluetoothOn,
            permitted,
        )
        reconnect(
            BleCyclingProvider,
            RideStore.cyclingDeviceAddress,
            RideStore.cyclingDeviceName,
            RideStore.cyclingAutoConnect,
            bluetoothOn,
            permitted,
        )
    }

    private fun reconnect(
        provider: BleSensorProvider,
        address: String?,
        name: String?,
        autoConnect: Boolean,
        bluetoothOn: Boolean,
        permitted: Boolean,
    ) {
        val link = SavedSensorLink(address, autoConnect)
        if (!SensorAutoConnectPolicy.shouldAttempt(link, bluetoothOn, permitted, provider.isLinkActiveFor(address))) {
            return
        }
        provider.reconnectSaved(address, name)
    }
}
