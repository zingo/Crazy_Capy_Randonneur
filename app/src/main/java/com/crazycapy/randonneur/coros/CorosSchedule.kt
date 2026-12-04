/*
 * Copyright (c) 2026 Crazy Capy Randonneur contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crazycapy.randonneur.coros

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class CorosScheduledWorkout(
    val id: String? = null,
    val title: String? = null,
    val date: String? = null,
    val startTimestampSec: Long? = null,
    val durationSec: Double? = null,
    val distanceM: Double? = null,
    val sportType: Int? = null,
    val status: String? = null,
) {
    fun localDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
        parseScheduleDate(date)
            ?: startTimestampSec?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate() }

    fun isCancelled(): Boolean {
        val value = status?.trim()?.lowercase() ?: return false
        return value.contains("cancel") || value.contains("skip") || value.contains("deleted")
    }
}

object CorosScheduleParser {
    private const val MAX_DEPTH = 10
    private val ID_KEYS = arrayOf(
        "id", "scheduleId", "schedule_id", "workoutId", "workout_id", "trainingId",
        "training_id", "planId", "plan_id",
    )
    private val NAME_KEYS = arrayOf(
        "name", "title", "workoutName", "workout_name", "trainingName", "training_name",
        "planName", "plan_name", "courseName", "course_name",
    )
    private val DATE_KEYS = arrayOf(
        "date", "day", "workoutDate", "workout_date", "trainingDate", "training_date",
        "scheduleDate", "schedule_date", "startDate", "start_date",
    )
    private val START_KEYS = arrayOf(
        "startTimestamp", "start_timestamp", "startTime", "start_time", "startTimeSec",
        "start_time_sec", "startSec", "start", "timestamp",
    )
    private val DURATION_KEYS = arrayOf(
        "duration", "durationSec", "duration_s", "durationSeconds", "time", "time_s",
        "estimatedDuration", "estimated_duration", "totalTime", "total_time",
    )
    private val DISTANCE_KEYS = arrayOf(
        "distance", "distanceM", "distance_m", "distanceMeters", "totalDistance",
        "total_distance",
    )
    private val SPORT_KEYS = arrayOf(
        "sportType", "sport_type", "sportTypeCode", "sport_type_code", "sport",
    )
    private val STATUS_KEYS = arrayOf("status", "state", "workoutStatus", "workout_status")
    private val TEXT_NAME = Regex("(?i)\\b(?:name|title|workout|training)\\b\\s*[:=]\\s*(.+)")
    private val TEXT_DATE = Regex("\\b(20\\d{2}-?\\d{2}-?\\d{2})\\b")
    private val TEXT_START =
        Regex("(?i)\\bstart(?:_?timestamp|_?time|_?sec)?\\b\\s*[:=]\\s*(\\d{9,13})")
    private val TEXT_STATUS = Regex("(?i)\\b(?:status|state)\\b\\s*[:=]\\s*([A-Za-z _-]+)")
    private val NUMBER = Regex("([0-9]+(?:[.,][0-9]+)?)")

    fun parse(lines: List<String>, zone: ZoneId = ZoneId.systemDefault()): List<CorosScheduledWorkout> {
        val text = lines.joinToString("\n")
        if (text.isBlank()) return emptyList()
        val fromJson = jsonObjects(text).mapNotNull { workoutFromObject(it, zone) }
        val workouts = if (fromJson.isNotEmpty()) fromJson else textWorkouts(text, zone)
        return workouts
            .distinctBy { it.id ?: (it.title to it.date to it.startTimestampSec) }
            .sortedWith(
                compareBy<CorosScheduledWorkout> { it.localDate(zone) ?: LocalDate.MAX }
                    .thenBy { it.startTimestampSec ?: Long.MAX_VALUE }
                    .thenBy { it.title ?: "" },
            )
    }

    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): List<CorosScheduledWorkout> =
        parse(listOf(text), zone)

    private fun workoutFromObject(obj: JSONObject, zone: ZoneId): CorosScheduledWorkout? {
        val title = firstString(obj, NAME_KEYS)
        val start = firstTimestamp(obj, START_KEYS)
        val date = firstString(obj, DATE_KEYS)?.takeIf { parseScheduleDate(it) != null }
        val duration = firstDouble(obj, DURATION_KEYS)
        val distance = firstDouble(obj, DISTANCE_KEYS)
        val sport = firstInt(obj, SPORT_KEYS)
        val status = firstString(obj, STATUS_KEYS)
        val id = firstString(obj, ID_KEYS)
        if (title == null && start == null && date == null && duration == null &&
            distance == null && sport == null
        ) {
            return null
        }
        return CorosScheduledWorkout(
            id = id,
            title = title,
            date = date ?: start?.let {
                Instant.ofEpochSecond(it).atZone(zone).toLocalDate().toString()
            },
            startTimestampSec = start,
            durationSec = duration,
            distanceM = distance,
            sportType = sport,
            status = status,
        )
    }

    private fun textWorkouts(text: String, zone: ZoneId): List<CorosScheduledWorkout> {
        val blocks = mutableListOf<MutableList<String>>()
        text.lines().forEach { line ->
            if (line.isBlank()) {
                if (blocks.isNotEmpty() && blocks.last().isNotEmpty()) blocks.add(mutableListOf())
            } else {
                if (blocks.isEmpty()) blocks.add(mutableListOf())
                blocks.last().add(line)
            }
        }
        return blocks.filter { it.isNotEmpty() }.mapNotNull { block ->
            val body = block.joinToString("\n")
            val date = TEXT_DATE.find(body)?.groupValues?.get(1)
            val start = TEXT_START.find(body)?.groupValues?.get(1)?.toLongOrNull()
                ?.let(::normalizeTimestamp)
            val name = block.firstNotNullOfOrNull { line ->
                TEXT_NAME.find(line)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            } ?: block.firstOrNull {
                it.count { ch -> ch.isLetter() } > 3 &&
                    TEXT_DATE.find(it) == null &&
                    !it.contains("=") && !it.contains(":")
            }
            val duration = parseDuration(body)
            val distance = parseDistance(body)
            if (date == null && start == null && name == null) return@mapNotNull null
            CorosScheduledWorkout(
                title = name,
                date = date ?: start?.let {
                    Instant.ofEpochSecond(it).atZone(zone).toLocalDate().toString()
                },
                startTimestampSec = start,
                durationSec = duration,
                distanceM = distance,
                status = TEXT_STATUS.find(body)?.groupValues?.get(1)?.trim(),
            )
        }
    }

    private fun jsonObjects(text: String): List<JSONObject> {
        val root = jsonRoot(text) ?: return emptyList()
        val out = mutableListOf<JSONObject>()
        collectObjects(root, out, 0)
        return out
    }

    private fun collectObjects(value: Any?, out: MutableList<JSONObject>, depth: Int) {
        if (depth > MAX_DEPTH) return
        when (value) {
            is JSONObject -> {
                out.add(value)
                value.keys().forEach { key -> collectObjects(value.opt(key), out, depth + 1) }
            }
            is JSONArray -> {
                for (index in 0 until value.length()) {
                    collectObjects(value.opt(index), out, depth + 1)
                }
            }
        }
    }

    private fun jsonRoot(text: String): Any? {
        val clean = text.trim()
        if (clean.startsWith("[")) return runCatching { JSONArray(clean) }.getOrNull()
        if (clean.startsWith("{")) return runCatching { JSONObject(clean) }.getOrNull()
        return null
    }

    private fun firstString(obj: JSONObject, keys: Array<String>): String? {
        for (key in keys) {
            when (val value = obj.opt(key)) {
                null, JSONObject.NULL -> Unit
                is String -> value.takeIf { it.isNotBlank() }?.let { return it }
                is Number, is Boolean -> return value.toString()
            }
        }
        return null
    }

    private fun firstInt(obj: JSONObject, keys: Array<String>): Int? {
        for (key in keys) {
            when (val value = obj.opt(key)) {
                is Number -> return value.toInt()
                is String -> value.trim().toIntOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun firstDouble(obj: JSONObject, keys: Array<String>): Double? {
        for (key in keys) {
            when (val value = obj.opt(key)) {
                is Number -> return value.toDouble()
                is String -> value.trim().toDoubleOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun firstTimestamp(obj: JSONObject, keys: Array<String>): Long? {
        for (key in keys) {
            val parsed = parseTimestamp(obj.opt(key))
            if (parsed != null) return parsed
        }
        return null
    }

    private fun parseTimestamp(value: Any?): Long? = when (value) {
        is Number -> normalizeTimestamp(value.toLong())
        is String -> value.trim().toLongOrNull()?.let(::normalizeTimestamp)
            ?: runCatching { Instant.parse(value).epochSecond }.getOrNull()
        else -> null
    }

    private fun normalizeTimestamp(value: Long): Long = when {
        value in 1L..2_000_000_000L -> value
        value in 1_000_000_000_000L..9_999_999_999_999L -> value / 1000L
        else -> value
    }

    private fun parseDuration(text: String): Double? {
        val match = Regex("(?i)\\b(?:duration|time|length)\\b\\s*[:=]?\\s*([0-9][0-9hHmMsS:.,\\s]*)")
            .find(text)?.groupValues?.get(1) ?: return null
        val clean = match.trim()
        if (clean.contains(":")) {
            val parts = clean.split(":").mapNotNull { it.trim().toDoubleOrNull() }
            if (parts.isEmpty()) return null
            var seconds = 0.0
            parts.forEach { seconds = seconds * 60.0 + it }
            return seconds
        }
        val unitMatches = Regex(
            "(?i)([0-9]+(?:[.,][0-9]+)?)\\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)\\b",
        ).findAll(clean).toList()
        if (unitMatches.isNotEmpty()) {
            return unitMatches.sumOf { match ->
                val amount = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 0.0
                when (match.groupValues[2].lowercase()) {
                    "h", "hr", "hrs", "hour", "hours" -> amount * 3600.0
                    "m", "min", "mins", "minute", "minutes" -> amount * 60.0
                    else -> amount
                }
            }
        }
        return NUMBER.find(clean)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
    }

    private fun parseDistance(text: String): Double? {
        val match = Regex("(?i)\\b(?:distance|length)\\b\\s*[:=]?\\s*([0-9][0-9.,]*\\s*(?:km|m|mi|mile|miles)?)")
            .find(text)?.groupValues?.get(1) ?: return null
        val number = NUMBER.find(match)?.groupValues?.get(1)?.replace(',', '.')
            ?.toDoubleOrNull() ?: return null
        val lower = match.lowercase()
        return when {
            lower.contains("km") -> number * 1000.0
            lower.contains("mile") || Regex("\\dmi\\b").containsMatchIn(lower) -> number * 1609.344
            else -> number
        }
    }
}

object CorosScheduleSelector {
    fun relevant(
        workouts: List<CorosScheduledWorkout>,
        today: LocalDate,
        nowSec: Long? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): CorosScheduledWorkout? {
        val active = workouts.filterNot { it.isCancelled() }
        val dated = active.mapNotNull { workout ->
            workout.localDate(zone)?.let { it to workout }
        }
        val todayItems = dated.filter { it.first == today }.map { it.second }
        if (todayItems.isNotEmpty()) {
            if (nowSec != null) {
                todayItems.filter { (it.startTimestampSec ?: Long.MAX_VALUE) >= nowSec }
                    .minWithOrNull(compareBy({ it.startTimestampSec ?: Long.MAX_VALUE }, { it.title ?: "" }))
                    ?.let { return it }
            }
            return todayItems.minWith(
                compareBy({ it.startTimestampSec ?: Long.MAX_VALUE }, { it.title ?: "" }),
            )
        }
        return dated.filter { it.first > today }
            .minWithOrNull(
                compareBy<Pair<LocalDate, CorosScheduledWorkout>> { it.first }
                    .thenBy { it.second.startTimestampSec ?: Long.MAX_VALUE }
                    .thenBy { it.second.title ?: "" },
            )
            ?.second
    }
}

internal fun parseScheduleDate(value: String?): LocalDate? {
    val clean = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val datePart = clean.substringBefore('T').substringBefore(' ')
    return runCatching { LocalDate.parse(datePart) }.getOrNull()
        ?: runCatching {
            LocalDate.parse(datePart, DateTimeFormatter.BASIC_ISO_DATE)
        }.getOrNull()
        ?: runCatching { Instant.parse(clean).atZone(ZoneId.systemDefault()).toLocalDate() }
            .getOrNull()
        ?: try {
            LocalDate.parse(datePart, DateTimeFormatter.ofPattern("yyyy/MM/dd"))
        } catch (_: DateTimeParseException) {
            null
        }
}
