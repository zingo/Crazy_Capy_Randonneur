/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BreadcrumbSamplingTest {

    @Test
    fun defaultsToTwentyMetresAndSanitizesUnknownValues() {
        assertEquals(20, BreadcrumbSampling.DEFAULT_STEP_M)
        assertEquals(20, BreadcrumbSampling.sanitize(null))
        assertEquals(20, BreadcrumbSampling.sanitize(0))
        assertEquals(20, BreadcrumbSampling.sanitize(15))
        assertEquals(10, BreadcrumbSampling.sanitize(10))
        assertEquals(20, BreadcrumbSampling.sanitize(20))
    }

    @Test
    fun exposesOnlyTheSupportedSteps() {
        assertEquals(listOf(10, 20), BreadcrumbSampling.STEPS_M)
    }

    @Test
    fun decisionUsesTheConfiguredStep() {
        assertFalse(BreadcrumbSampling.shouldRecord(9.9, 10))
        assertTrue(BreadcrumbSampling.shouldRecord(10.0, 10))

        assertFalse(BreadcrumbSampling.shouldRecord(19.9, 20))
        assertTrue(BreadcrumbSampling.shouldRecord(20.0, 20))

        assertFalse(BreadcrumbSampling.shouldRecord(19.9, null))
        assertTrue(BreadcrumbSampling.shouldRecord(20.0, 99))
    }
}
