/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.coros

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CorosSyncPolicyTest {

    @Test
    fun autoSyncRequiresConnectedStatus() {
        assertTrue(CorosSyncPolicy.canAutoSync(true, CorosStatus.CONNECTED))
        assertFalse(CorosSyncPolicy.canAutoSync(true, CorosStatus.ERROR))
        assertFalse(CorosSyncPolicy.canAutoSync(true, CorosStatus.NOT_CONNECTED))
        assertFalse(CorosSyncPolicy.canAutoSync(true, CorosStatus.WAITING))
        assertFalse(CorosSyncPolicy.canAutoSync(false, CorosStatus.CONNECTED))
    }

    @Test
    fun buttonLabelReflectsRetryAndExistingMatch() {
        assertEquals("Sync COROS", CorosSyncPolicy.buttonLabel(false, null))
        assertEquals("Syncing…", CorosSyncPolicy.buttonLabel(false, CorosRideSync(syncing = true)))
        assertEquals("Retry sync", CorosSyncPolicy.buttonLabel(false, CorosRideSync(completedAtMs = 1)))
        assertEquals("Sync again", CorosSyncPolicy.buttonLabel(true, null))
        assertEquals("Sync again", CorosSyncPolicy.buttonLabel(true, CorosRideSync(error = "x")))
    }

    @Test
    fun noMatchExplainsWindowAndRetry() {
        val message = CorosSyncPolicy.noMatchMessage(1000, 4600)

        assertTrue(message.contains("No COROS activity overlapped"))
        assertTrue(message.contains("last 14 days"))
        assertTrue(message.contains("Sync again"))
        assertTrue(message.contains("–"))
    }

    @Test
    fun keepingExistingMatchStillOffersRetry() {
        val message = CorosSyncPolicy.keepExistingMessage(1000, 4600)

        assertTrue(message.contains("keeping the existing match"))
        assertTrue(message.contains("Sync again"))
    }

    @Test
    fun lastAttemptLinePrefersCompletedAttempt() {
        val line = CorosSyncPolicy.lastAttemptLine(
            CorosRideSync(attemptMs = 1000, completedAtMs = 2000),
            enrichmentSyncedAtMs = 3000,
        )

        assertTrue(line!!.startsWith("Last attempt "))
    }

    @Test
    fun lastAttemptFallsBackToStoredEnrichment() {
        val line = CorosSyncPolicy.lastAttemptLine(null, 3000)

        assertTrue(line!!.startsWith("Last attempt "))
    }
}
