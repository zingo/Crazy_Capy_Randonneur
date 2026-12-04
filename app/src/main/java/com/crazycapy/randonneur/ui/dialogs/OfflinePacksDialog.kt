/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.crazycapy.randonneur.cache.OfflineDetailStrategy
import com.crazycapy.randonneur.cache.OfflineEstimateCalculator
import com.crazycapy.randonneur.cache.OfflineLimits
import com.crazycapy.randonneur.cache.OfflinePackGroup
import com.crazycapy.randonneur.cache.OfflinePackInfo
import com.crazycapy.randonneur.cache.OfflinePackStatus
import com.crazycapy.randonneur.cache.OfflinePrune
import com.crazycapy.randonneur.cache.OfflineRefresh
import com.crazycapy.randonneur.cache.RouteOfflinePack
import com.crazycapy.randonneur.cache.RoutePrepare
import com.crazycapy.randonneur.cache.groupOfflinePacks
import com.crazycapy.randonneur.service.PrepareService
import com.crazycapy.randonneur.state.RideStore
import com.crazycapy.randonneur.state.RouteStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun OfflinePacksDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var packs by remember { mutableStateOf<List<OfflinePackInfo>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<DeleteRequest?>(null) }
    var pruneNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(OfflinePrune.revision) {
        pruneNotice = OfflinePrune.takeNotice()
    }

    LaunchedEffect(refresh, OfflinePrune.revision) {
        packs = null
        RouteOfflinePack.listPacks(context) { list ->
            packs = list
            busy = false
        }
    }

    val prepareState = RoutePrepare.state
    LaunchedEffect(
        prepareState.running,
        prepareState.paused,
        prepareState.done,
        prepareState.cancelled,
    ) {
        if (message?.startsWith("Refreshing") == true && !prepareState.running && !prepareState.paused) {
            message = null
            refresh++
        }
    }

    val groups = packs?.let { groupOfflinePacks(it, System.currentTimeMillis(), RideStore.offlineExpiryDays) }
    val totalBytes = groups?.sumOf { it.bytes } ?: 0L
    val capBytes = OfflineLimits.capBytes(RideStore.offlineStorageCapMb)
    val expiredGroups = groups?.filter { it.expired }.orEmpty()
    val routeGroupCount = groups?.count { !it.legacy } ?: 0
    val legacyCount = groups?.count { it.legacy } ?: 0
    val libraryRouteIds = remember(RouteStore.routes) { RouteStore.routes.map { it.id }.toSet() }

    fun refreshGroup(group: OfflinePackGroup) {
        val routeId = group.routeId ?: return
        val track = RouteStore.loadTrack(context, routeId)
        if (track == null) {
            message = "Route not found"
            return
        }
        val estimate = OfflineEstimateCalculator.estimate(track, group.strategy, 1, group.tuning)
        val plan = OfflineRefresh.plan(group, totalBytes, estimate, RideStore.offlineStorageCapMb)
        if (!plan.allowed) {
            message = "Not enough offline storage: packs use ${formatBytes(totalBytes)} of " +
                "${RideStore.offlineStorageCapMb} MB, refreshing this group estimates up to " +
                "${formatBytes(plan.estimateBytes)}. Delete packs or raise the cap."
            return
        }
        busy = true
        message = "Refreshing ${group.name}…"
        RouteOfflinePack.deletePacks(context, plan.ids) {
            PrepareService.start(
                context,
                track,
                group.strategy,
                bothThemes = false,
                tuning = group.tuning,
                targetStyle = group.style,
            )
            refresh++
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Offline map packs") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                pruneNotice?.let { notice ->
                    Text(
                        notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                message?.let { text ->
                    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                }
                if (groups == null) {
                    Text("Loading…", style = MaterialTheme.typography.bodySmall)
                } else if (groups.isEmpty()) {
                    if (message?.startsWith("Refreshing") != true) {
                        Text(
                            "No offline map packs yet. Prepare a route offline to download one.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    val counts = buildString {
                        append("$routeGroupCount route group")
                        if (routeGroupCount != 1) append("s")
                        if (legacyCount > 0) {
                            append(" · $legacyCount legacy")
                        }
                    }
                    val capText = capBytes?.let {
                        val percent = if (it > 0) (totalBytes.toDouble() / it * 100).toInt() else 0
                        "${formatBytes(it)} cap · $percent% used"
                    } ?: "unlimited"
                    Text(
                        "$counts · ${formatBytes(totalBytes)} of $capText",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (expiredGroups.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${expiredGroups.size} expired",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    pendingDelete = DeleteRequest(
                                        title = "Delete expired packs?",
                                        body = "Remove ${expiredGroups.size} expired pack group" +
                                            "${if (expiredGroups.size == 1) "" else "s"} " +
                                            "(${formatBytes(expiredGroups.sumOf { it.bytes })})? " +
                                            "You can prepare them again later.",
                                        ids = expiredGroups.flatMap { it.ids },
                                    )
                                },
                            ) { Text("Delete expired") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    groups.forEach { pack ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (pack.legacy) "Legacy / unknown" else pack.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                )
                                Text(
                                    if (pack.legacy) {
                                        "Metadata unknown · ${themeLabel(pack.theme)} theme"
                                    } else {
                                        "${strategyText(pack.strategy)} · ${themeLabel(pack.theme)} theme"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                )
                                if (!pack.legacy) {
                                    Text(
                                        "${formatKm(pack.tuning.segmentMeters)} km segments · " +
                                            "${formatKm(pack.tuning.corridorPadMeters)} km corridor · " +
                                            "${formatKm(pack.tuning.turnPadMeters)} km turn boxes · " +
                                            "zoom ≤ ${pack.tuning.maxZoom}",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                    )
                                }
                                Text(
                                    "${pack.segments} segment${if (pack.segments == 1) "" else "s"} · " +
                                        "${formatBytes(pack.bytes)} · " +
                                        (pack.createdAt?.let { "prepared ${formatDate(it)} (${ageText(pack.ageDays)})" }
                                            ?: "prepared date unknown") +
                                        " · ${statusText(pack.status)}" +
                                        if (pack.expired) " · EXPIRED" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (pack.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            if (!pack.legacy) {
                                if (OfflineRefresh.canRefresh(pack, libraryRouteIds)) {
                                    TextButton(
                                        enabled = !busy,
                                        onClick = { refreshGroup(pack) },
                                    ) { Text("Refresh") }
                                } else {
                                    Text(
                                        "Route not found",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            }
                            IconButton(
                                enabled = !busy,
                                onClick = {
                                    pendingDelete = DeleteRequest(
                                        title = "Delete offline pack?",
                                        body = "Remove ${if (pack.legacy) "this legacy pack" else "“${pack.name}”"} · " +
                                            "${pack.segments} segment${if (pack.segments == 1) "" else "s"}, " +
                                            "${formatBytes(pack.bytes)}? Prepare it offline again to restore.",
                                        ids = pack.ids,
                                    )
                                },
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete ${pack.name}",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                    if (busy) {
                        Spacer(Modifier.height(8.dp))
                        Text("Working…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && !packs.isNullOrEmpty(),
                onClick = {
                    pendingDelete = DeleteRequest(
                        title = "Delete all offline packs?",
                        body = "Remove all offline map packs (${formatBytes(totalBytes)})? " +
                            "Offline navigation stops working for every route until you prepare again.",
                        ids = null,
                    )
                },
            ) { Text("Delete all") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Close") }
        },
    )

    pendingDelete?.let { request ->
        AlertDialog(
            onDismissRequest = { if (!busy) pendingDelete = null },
            title = { Text(request.title) },
            text = { Text(request.body) },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        pendingDelete = null
                        busy = true
                        message = null
                        pruneNotice = null
                        RouteOfflinePack.deletePacks(context, request.ids) {
                            refresh++
                        }
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingDelete = null }) { Text("Keep") }
            },
        )
    }
}

private data class DeleteRequest(
    val title: String,
    val body: String,
    val ids: Collection<Long>?,
)

private fun strategyText(strategy: OfflineDetailStrategy): String = when (strategy) {
    OfflineDetailStrategy.STANDARD -> "Standard"
    OfflineDetailStrategy.TURN_FOCUSED -> "Turn-focused"
}

private fun themeLabel(theme: String): String = when (theme.lowercase(Locale.ROOT)) {
    "dark" -> "Dark"
    "light" -> "Light"
    else -> theme.replaceFirstChar { it.uppercase(Locale.ROOT) }
}

private fun statusText(status: OfflinePackStatus): String = when (status) {
    OfflinePackStatus.COMPLETE -> "Complete"
    OfflinePackStatus.DOWNLOADING -> "Downloading"
    OfflinePackStatus.INCOMPLETE -> "Incomplete"
}

private fun formatBytes(bytes: Long?): String {
    if (bytes == null) return "—"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "${kb.toInt()} kB"
    return "%.1f MB".format(kb / 1024.0)
}

private fun formatKm(meters: Double): String {
    val km = meters / 1000.0
    return if (km % 1.0 == 0.0) km.toInt().toString() else "%.2f".format(km).trimEnd('0').trimEnd('.')
}

private fun formatDate(createdAt: Long?): String {
    if (createdAt == null) return "—"
    return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(createdAt))
}

private fun ageText(ageDays: Long?): String = when {
    ageDays == null -> "age unknown"
    ageDays == 0L -> "today"
    else -> "$ageDays day${if (ageDays == 1L) "" else "s"} old"
}
