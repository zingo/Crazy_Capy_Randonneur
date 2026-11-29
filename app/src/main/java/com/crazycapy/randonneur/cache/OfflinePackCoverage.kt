/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.cache

enum class OfflineCoverageState { NONE, PARTIAL, READY }

data class OfflineCoverage(
    val state: OfflineCoverageState,
    val completeSegments: Int,
    val totalSegments: Int,
)

object OfflinePackCoverage {

    fun calculate(
        packs: List<OfflinePackInfo>,
        routeId: String,
        trackHash: String,
        strategy: OfflineDetailStrategy,
        tuning: OfflineTuning,
        themes: Set<String>,
        segmentCount: Int,
    ): OfflineCoverage {
        if (segmentCount <= 0 || themes.isEmpty()) {
            return OfflineCoverage(OfflineCoverageState.NONE, 0, 0)
        }
        val total = segmentCount * themes.size
        val present = packs.asSequence()
            .filter { pack ->
                (pack.routeId == routeId || pack.trackHash == trackHash) &&
                    pack.trackHash == trackHash &&
                    pack.strategy == strategy &&
                    pack.tuning.signature == tuning.signature &&
                    pack.status == OfflinePackStatus.COMPLETE &&
                    pack.theme in themes &&
                    pack.segmentCount == segmentCount &&
                    pack.segmentIndex in 0 until segmentCount
            }
            .map { it.theme to it.segmentIndex }
            .toSet()
        val state = when {
            present.isEmpty() -> OfflineCoverageState.NONE
            present.size >= total -> OfflineCoverageState.READY
            else -> OfflineCoverageState.PARTIAL
        }
        return OfflineCoverage(state, present.size, total)
    }
}
