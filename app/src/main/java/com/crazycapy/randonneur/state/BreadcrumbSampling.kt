/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.state

/**
 * Steps used when deciding whether a new fix becomes a breadcrumb point.
 * A longer step writes fewer points, so the live line and the saved GPX are
 * cheaper to keep current on a multi-hour ride.
 */
object BreadcrumbSampling {

    const val STEP_10_M = 10
    const val STEP_20_M = 20
    const val DEFAULT_STEP_M = STEP_20_M

    val STEPS_M = listOf(STEP_10_M, STEP_20_M)

    fun sanitize(stepM: Int?): Int =
        if (stepM != null && stepM in STEPS_M) stepM else DEFAULT_STEP_M

    fun stepMeters(stepM: Int?): Double = sanitize(stepM).toDouble()

    fun shouldRecord(distanceM: Double, stepM: Int?): Boolean =
        distanceM >= stepMeters(stepM)
}
