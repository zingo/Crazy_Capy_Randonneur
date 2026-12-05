/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SidecarBufferTest {

    @Test
    fun flushesAfterTheRowThreshold() {
        val buffer = SidecarBuffer(maxRows = 3, maxAgeMs = 60_000)
        buffer.append("1000,120", 0)
        assertFalse(buffer.shouldFlush(0))
        buffer.append("2000,121", 0)
        assertFalse(buffer.shouldFlush(0))
        buffer.append("3000,122", 0)
        assertTrue(buffer.shouldFlush(0))
        assertEquals(3, buffer.pendingRows)
        assertEquals("1000,120\n2000,121\n3000,122\n", buffer.drain())
        assertTrue(buffer.isEmpty)
    }

    @Test
    fun flushesOnAgeEvenWhenFewRowsAreQueued() {
        val buffer = SidecarBuffer(maxRows = 100, maxAgeMs = 5_000)
        buffer.append("1000,120", 1_000)
        assertFalse(buffer.shouldFlush(5_999))
        assertTrue(buffer.shouldFlush(6_000))
    }

    @Test
    fun forceFlushHandlesFinalRowsAndClearDropsThem() {
        val buffer = SidecarBuffer(maxRows = 100, maxAgeMs = 60_000)
        buffer.append("1000,120", 0)
        assertTrue(buffer.shouldFlush(0, force = true))
        buffer.clear()
        assertTrue(buffer.isEmpty)
        assertFalse(buffer.shouldFlush(60_000, force = true))
        assertEquals("", buffer.drain())
    }
}
