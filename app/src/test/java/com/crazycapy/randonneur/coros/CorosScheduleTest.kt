/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.coros

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class CorosScheduleTest {

    private val today = LocalDate.of(2026, 11, 29)

    private fun workouts(text: String): List<CorosScheduledWorkout> =
        CorosScheduleParser.parse(text, ZoneId.of("UTC"))

    @Test
    fun parsesJsonWorkoutsAndDropsWrapperObjects() {
        val parsed = workouts(
            """
            {"data":{"items":[
              {"id":"a","title":"Sweet spot","date":"2026-11-29","duration":3600,
               "distance":45000,"sportType":1,"status":"planned"},
              {"id":"b","name":"Recovery","date":"2026-12-01","duration":2400}
            ]}}
            """.trimIndent(),
        )

        assertEquals(2, parsed.size)
        assertEquals("Sweet spot", parsed[0].title)
        assertEquals(3600.0, parsed[0].durationSec ?: 0.0, 0.001)
        assertEquals(45000.0, parsed[0].distanceM ?: 0.0, 0.001)
        assertEquals("Recovery", parsed[1].title)
    }

    @Test
    fun parsesTextSchedule() {
        val parsed = workouts(
            """
            Workout: Hill repeats
            Date: 2026-11-29
            Duration: 1 h 15 min
            Distance: 32 km
            """.trimIndent(),
        )

        assertEquals(1, parsed.size)
        assertEquals("Hill repeats", parsed[0].title)
        assertEquals("2026-11-29", parsed[0].date)
        assertEquals(4500.0, parsed[0].durationSec ?: 0.0, 0.001)
        assertEquals(32000.0, parsed[0].distanceM ?: 0.0, 0.001)
    }

    @Test
    fun derivesDateFromTimestamp() {
        val start = Instant.parse("2026-11-29T09:00:00Z").epochSecond
        val parsed = CorosScheduleSelector.relevant(
            listOf(CorosScheduledWorkout(title = "Morning", startTimestampSec = start)),
            today,
            zone = ZoneId.of("UTC"),
        )

        assertEquals("Morning", parsed?.title)
        assertEquals(today, parsed?.localDate(ZoneId.of("UTC")))
    }

    @Test
    fun selectsTodaysEarliestWorkoutWhenMultipleToday() {
        val parsed = CorosScheduleSelector.relevant(
            listOf(
                CorosScheduledWorkout(id = "late", title = "Late", date = "2026-11-29", startTimestampSec = 7200),
                CorosScheduledWorkout(id = "early", title = "Early", date = "2026-11-29", startTimestampSec = 3600),
                CorosScheduledWorkout(id = "tomorrow", title = "Tomorrow", date = "2026-11-30"),
            ),
            today,
            zone = ZoneId.of("UTC"),
        )

        assertEquals("Early", parsed?.title)
    }

    @Test
    fun selectsNextUpcomingDayWhenNothingToday() {
        val parsed = CorosScheduleSelector.relevant(
            listOf(
                CorosScheduledWorkout(id = "later", title = "Later", date = "2026-12-02"),
                CorosScheduledWorkout(id = "next", title = "Next", date = "2026-11-30"),
            ),
            today,
            zone = ZoneId.of("UTC"),
        )

        assertEquals("Next", parsed?.title)
    }

    @Test
    fun prefersUpcomingTodayWhenNowIsKnown() {
        val parsed = CorosScheduleSelector.relevant(
            listOf(
                CorosScheduledWorkout(id = "past", title = "Past", date = "2026-11-29", startTimestampSec = 3600),
                CorosScheduledWorkout(id = "soon", title = "Soon", date = "2026-11-29", startTimestampSec = 9000),
            ),
            today,
            nowSec = 7200,
            zone = ZoneId.of("UTC"),
        )

        assertEquals("Soon", parsed?.title)
    }

    @Test
    fun skipsCancelledAndPastWorkouts() {
        val parsed = CorosScheduleSelector.relevant(
            listOf(
                CorosScheduledWorkout(title = "Cancelled", date = "2026-11-29", status = "cancelled"),
                CorosScheduledWorkout(title = "Old", date = "2026-11-28"),
            ),
            today,
            zone = ZoneId.of("UTC"),
        )

        assertNull(parsed)
    }

    @Test
    fun returnsNullForEmptySchedule() {
        assertNull(CorosScheduleSelector.relevant(emptyList(), today))
        assertTrue(CorosScheduleParser.parse("").isEmpty())
    }
}
