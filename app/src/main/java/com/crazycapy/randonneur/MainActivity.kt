/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import com.crazycapy.randonneur.ble.BleCyclingProvider
import com.crazycapy.randonneur.ble.BleHrProvider
import com.crazycapy.randonneur.ble.BleSensorAutoConnect
import com.crazycapy.randonneur.cache.OfflinePrune
import com.crazycapy.randonneur.cache.PrepareRecovery
import com.crazycapy.randonneur.coros.CorosController
import com.crazycapy.randonneur.gpx.TrackLoader
import com.crazycapy.randonneur.radar.RadarClient
import com.crazycapy.randonneur.service.PrepareRecoveryWork
import com.crazycapy.randonneur.state.RideHistory
import com.crazycapy.randonneur.state.RideStore
import com.crazycapy.randonneur.state.RouteStore
import com.crazycapy.randonneur.ui.screen.NavigationMapScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContext = applicationContext
        RouteStore.init(appContext)
        RouteStore.loadSettings(appContext)
        CorosController.init(appContext)
        BleHrProvider.init(appContext)
        BleCyclingProvider.init(appContext)
        BleSensorAutoConnect.init(appContext)
        OfflinePrune.pruneAtStartup(appContext)
        if (PrepareRecovery.load(appContext) != null) {
            if (PrepareRecoveryWork.workerRunning) {
                PrepareRecoveryWork.ensure(appContext)
            } else {
                PrepareRecoveryWork.enqueue(appContext)
            }
        }
        loadResumeState(appContext)
        if (!RideStore.active) {
            val recovered = RideHistory.recoverInProgress(appContext)
            if (recovered != null) RideStore.status = "Recovered unfinished ride: ${recovered.name}"
        }
        when (intent?.action) {
            "com.crazycapy.randonneur.SHORTCUT_FREE" -> RideStore.shortcutRequest = "free"
            "com.crazycapy.randonneur.SHORTCUT_RIDES" -> RideStore.shortcutRequest = "rides"
        }
        handleShareIntent(intent)
        RadarClient.launchConsent = { consentLauncher.launch(RadarClient.requestAccessIntent()) }

        setContent {
            LaunchedEffect(RideStore.darkMap) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !RideStore.darkMap
                    isAppearanceLightNavigationBars = !RideStore.darkMap
                }
            }
            val systemDark = isSystemInDarkTheme()
            MaterialTheme(
                colorScheme = if (systemDark) darkColorScheme() else lightColorScheme(),
            ) {
                NavigationMapScreen(
                    onImportRequest = { picker.launch(arrayOf("*/*")) },
                    onLoadSavedRoute = { id -> applySavedRoute(id) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        when (intent.action) {
            "com.crazycapy.randonneur.SHORTCUT_FREE" -> RideStore.shortcutRequest = "free"
            "com.crazycapy.randonneur.SHORTCUT_RIDES" -> RideStore.shortcutRequest = "rides"
        }
        handleShareIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        BleSensorAutoConnect.setForeground(true)
        BleSensorAutoConnect.reconnectSaved(this)
        RadarClient.refreshAvailability(this)
        RadarClient.restoreOverlay()
    }

    override fun onStop() {
        super.onStop()
        BleSensorAutoConnect.setForeground(false)
        // We are no longer drawing the map, and nothing on the overlay app's
        // side hands the rider their own radar display back on its own.
        RadarClient.releaseOverlay()
        RadarClient.suspendForBackground()
    }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadRoute(uri)
    }

    private val consentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        RadarClient.onConsentResult(this, result.resultCode, result.data)
    }

    private fun handleShareIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val stream = intent.extras?.get(Intent.EXTRA_STREAM) as? Uri
                if (stream != null) loadRoute(stream)
            }
            Intent.ACTION_VIEW -> intent.data?.let { loadRoute(it) }
            else -> {}
        }
    }

    private fun loadRoute(uri: Uri) {
        try {
            val track = TrackLoader.loadUri(this, uri)
            val saved = RouteStore.saveTrack(this, track)
            RideStore.track = track.withStorageId(saved.id)
            RideStore.status = "Route loaded: ${track.name}"
            clearSpeechMarkers()
        } catch (e: Exception) {
            RideStore.track = null
            RideStore.status = "Couldn't parse route: ${e.message}"
            Toast.makeText(this, RideStore.status, Toast.LENGTH_LONG).show()
        }
    }

    private fun applySavedRoute(savedRouteId: String) {
        val track = RouteStore.loadTrack(this, savedRouteId) ?: return
        RideStore.track = track
        RideStore.status = "Route loaded: ${track.name}"
        clearSpeechMarkers()
    }

    private fun clearSpeechMarkers() {
        RideStore.speechMarkers = emptyList()
        RideStore.speechMarkersVisible = false
    }

    private fun loadResumeState(context: Context) {
        val last = RouteStore.loadLastRide(context) ?: return
        RideStore.resumeRouteName = last.routeName
        RideStore.resumeReversed = last.reverse
        RideStore.resumeMode = last.mode
        RideStore.resumeAlongM = last.alongM
        RideStore.resumeElapsedSec = last.elapsedSec
    }
}
