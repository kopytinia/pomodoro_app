package io.github.kopytinia.pomodoro.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

val BackupJson = Json { encodeDefaults = true; prettyPrint = true }
fun newId(): String = UUID.randomUUID().toString()

@Serializable
data class FocusTag(val id: String, val name: String, val color: Long, val archived: Boolean = false)

@Serializable
data class FocusInterval(val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = endMs - startMs
}

@Serializable
data class FocusEvent(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val tagId: String? = null,
    val intervals: List<FocusInterval>,
    val source: String = "manual",
) {
    val durationMs: Long get() = intervals.sumOf { it.durationMs }
}

@Serializable
data class Preferences(
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val soundUri: String? = null,
)

@Serializable
enum class TimerMode {
    FOCUS, BREAK;
    fun next(): TimerMode = if (this == FOCUS) BREAK else FOCUS
}

data class ClockReading(val wallMs: Long, val elapsedMs: Long, val bootCount: Int)

@Serializable
data class ActiveTimer(
    val id: String,
    val mode: TimerMode,
    val startedAtMs: Long,
    val tagId: String?,
    val plannedMs: Long,
    val remainingMs: Long,
    val intervals: List<FocusInterval> = emptyList(),
    val activeWallMs: Long? = null,
    val activeElapsedMs: Long? = null,
    val bootCount: Int,
) {
    val paused: Boolean get() = activeElapsedMs == null
    fun remaining(clock: ClockReading): Long = if (paused || clock.bootCount != bootCount) {
        remainingMs
    } else {
        (remainingMs - (clock.elapsedMs - requireNotNull(activeElapsedMs)).coerceAtLeast(0)).coerceAtLeast(0)
    }
}

@Serializable
data class CompletedCycle(val id: String, val mode: TimerMode)

data class AppSnapshot(
    val tags: List<FocusTag> = emptyList(),
    val events: List<FocusEvent> = emptyList(),
    val preferences: Preferences = Preferences(),
    val timer: ActiveTimer? = null,
    val nextMode: TimerMode = TimerMode.FOCUS,
    val completedCycle: CompletedCycle? = null,
    val lastFocusTagId: String? = null,
)

@Serializable
data class Backup(
    val formatVersion: Int = 1,
    val exportedAtMs: Long,
    val tags: List<FocusTag>,
    val events: List<FocusEvent>,
    val preferences: Preferences,
)

object History {
    fun validate(tags: List<FocusTag>, events: List<FocusEvent>, preferences: Preferences, nowMs: Long) {
        require(preferences.focusMinutes in 1..1440 && preferences.breakMinutes in 1..1440) {
            "Durations must be between 1 minute and 24 hours."
        }
        require(tags.map { it.id }.distinct().size == tags.size) { "Duplicate tag IDs."
        }
        require(events.map { it.id }.distinct().size == events.size) { "Duplicate event IDs." }
        require(tags.all { it.id.isNotBlank() && it.name.isNotBlank() && it.name.length <= 60 && it.color in 0..0xFFFFFFFFL }) {
            "Tags need a name (up to 60 characters) and a valid color."
        }
        val ids = tags.map { it.id }.toSet()
        events.forEach { event ->
            require(event.id.isNotBlank() && event.startMs >= 0 && event.endMs > event.startMs && event.endMs <= nowMs) {
                "Events need a valid start and end in the past."
            }
            require(event.tagId == null || event.tagId in ids) { "An event refers to a missing tag." }
            require(event.intervals.isNotEmpty()) { "An event must contain focus time." }
            var previousEnd = event.startMs
            event.intervals.forEach { interval ->
                require(interval.startMs >= previousEnd && interval.endMs > interval.startMs && interval.endMs <= event.endMs) {
                    "Focus intervals must be ordered, within the session, and must not overlap."
                }
                previousEnd = interval.endMs
            }
        }
        val intervals = events.flatMap { it.intervals }.sortedBy { it.startMs }
        intervals.zipWithNext().forEach { (first, second) ->
            require(first.endMs <= second.startMs) { "This focus time overlaps another saved event." }
        }
    }

    fun parseBackup(text: String, nowMs: Long): Backup {
        val backup = BackupJson.decodeFromString<Backup>(text)
        require(backup.formatVersion == 1) { "This backup version is not supported." }
        validate(backup.tags, backup.events, backup.preferences, nowMs)
        return backup
    }

    fun dailyTotals(events: List<FocusEvent>, first: LocalDate, endExclusive: LocalDate, zone: ZoneId): Map<LocalDate, Map<String?, Long>> {
        val result = linkedMapOf<LocalDate, Map<String?, Long>>()
        var date = first
        while (date < endExclusive) {
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val totals = linkedMapOf<String?, Long>()
            events.forEach { event ->
                val duration = event.intervals.sumOf { (minOf(it.endMs, end) - maxOf(it.startMs, start)).coerceAtLeast(0) }
                if (duration > 0) totals[event.tagId] = (totals[event.tagId] ?: 0) + duration
            }
            result[date] = totals
            date = date.plusDays(1)
        }
        return result
    }

    fun onDay(event: FocusEvent, date: LocalDate, zone: ZoneId): Boolean =
        dailyTotals(listOf(event), date, date.plusDays(1), zone).getValue(date).isNotEmpty()
}

fun formatDuration(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) "%dh %02dm".format(seconds / 3600, seconds / 60 % 60)
    else if (seconds >= 60) "%dm %02ds".format(seconds / 60, seconds % 60)
    else "${seconds}s"
}
