/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

/**
 * Batches sidecar rows so a long ride does not open/close the file for every
 * sample. Flushes are driven by the existing service tick and checkpoint, not a
 * new timer. Whole rows are written together, and the decoder still tolerates a
 * torn final row after an unexpected process death.
 */
class SidecarBuffer(
    private val maxRows: Int = 8,
    private val maxAgeMs: Long = 5_000L,
) {
    private val text = StringBuilder()
    private var rows = 0
    private var firstQueuedAtMs = 0L

    val pendingRows: Int get() = rows
    val isEmpty: Boolean get() = rows == 0

    fun append(row: String, nowMs: Long) {
        if (rows == 0) firstQueuedAtMs = nowMs
        text.append(row).append('\n')
        rows++
    }

    fun shouldFlush(nowMs: Long, force: Boolean = false): Boolean {
        if (rows == 0) return false
        return force || rows >= maxRows || nowMs - firstQueuedAtMs >= maxAgeMs
    }

    fun drain(): String {
        val out = text.toString()
        text.setLength(0)
        rows = 0
        firstQueuedAtMs = 0L
        return out
    }

    fun clear() {
        text.setLength(0)
        rows = 0
        firstQueuedAtMs = 0L
    }
}
