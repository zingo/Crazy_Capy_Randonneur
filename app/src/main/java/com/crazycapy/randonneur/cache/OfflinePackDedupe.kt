/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.cache

data class OfflinePackIdentity(
    val id: Long,
    val routeId: String,
    val trackHash: String?,
    val strategy: OfflineDetailStrategy,
) {
    companion object {
        fun of(pack: OfflinePackInfo): OfflinePackIdentity? {
            val routeId = pack.routeId ?: return null
            return OfflinePackIdentity(pack.id, routeId, pack.trackHash, pack.strategy)
        }
    }
}

object OfflinePackDedupe {

    fun staleForReplacement(
        packs: List<OfflinePackIdentity>,
        routeId: String,
        trackHash: String,
        strategy: OfflineDetailStrategy,
    ): Set<Long> = packs.asSequence()
        .filter { it.routeId == routeId && it.strategy == strategy }
        .filter { it.trackHash != null && it.trackHash != trackHash }
        .map { it.id }
        .toSet()
}
