/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.crazycapy.randonneur.coros.CorosController
import com.crazycapy.randonneur.state.RideMode
import com.crazycapy.randonneur.state.RideStore
import com.crazycapy.randonneur.state.RouteStore

/**
 * Pre-start dialog: choose the riding direction before launching a ride.
 */
@Composable
internal fun StartRideDialog(
    mode: RideMode,
    onDismiss: () -> Unit,
    onStart: (reverse: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var reverse by remember { mutableStateOf(RideStore.reverse) }
    var radarSim by remember { mutableStateOf(RideStore.radarSimEnabled) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (mode) { RideMode.GHOST -> "Start ghost ride"; RideMode.FREE -> "Start free ride"; else -> "Start navigation" }) },
        text = {
            Column {
                if (mode == RideMode.FREE) {
                    Text(
                        "Ride without a route. Speed, distance, the ridden track and a GPX file are recorded.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        if (reverse) "Riding the route in reverse" else "Riding the route as recorded",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Switch(
                        checked = reverse,
                        onCheckedChange = { reverse = it },
                        modifier = Modifier.align(Alignment.Start),
                    )
                    Text(
                        "Reverse direction",
                        modifier = Modifier.align(Alignment.Start),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                CorosController.todayWorkout()?.let { workout ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "COROS today: " + (workout.title ?: "scheduled workout"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Start it on your watch. The COROS app has the details.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = { CorosController.openCorosApp(context) }) {
                        Text("Open COROS app")
                    }
                }
                if (mode == RideMode.GHOST) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Cars, trucks and bikes overtaking behind you (simulated rear radar)",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Switch(
                        checked = radarSim,
                        onCheckedChange = { radarSim = it },
                        modifier = Modifier.align(Alignment.Start),
                    )
                    Text(
                        "Simulate traffic behind",
                        modifier = Modifier.align(Alignment.Start),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                RideStore.radarSimEnabled = radarSim
                if (mode == RideMode.GHOST) RouteStore.saveSettings(context)
                onStart(reverse)
            }) { Text(when (mode) { RideMode.GHOST -> "Start ghost"; RideMode.FREE -> "Start"; else -> "Navigate" }) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
