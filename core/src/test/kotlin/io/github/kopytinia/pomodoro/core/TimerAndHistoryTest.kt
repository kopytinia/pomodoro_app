package io.github.kopytinia.pomodoro.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.*
import org.junit.Test

class TimerAndHistoryTest {
    private val start = Instant.parse("2026-12-17T09:00:00Z").toEpochMilli()
    private fun clock(seconds: Long) = ClockReading(start + seconds * 1000, 100_000 + seconds * 1000, 7)

    @Test fun `pause preserves remaining time and resuming excludes the gap`() {
        val timer = TimerEngine.start(TimerMode.FOCUS, 25, "reading", clock(0))
        val paused = TimerEngine.pause(timer, clock(600))
        assertEquals(900_000, paused.remaining(clock(900)))
        val resumed = TimerEngine.resume(paused, clock(900))
        val event = TimerEngine.savedEvent(resumed, clock(1800), completed = true)!!
        assertEquals(1_500_000, event.durationMs)
        assertEquals(2, event.intervals.size)
        assertEquals(timer.id, event.id)
        assertEquals("reading", event.tagId)
    }

    @Test fun `late completion saves only planned time`() {
        val timer = TimerEngine.start(TimerMode.FOCUS, 1, null, clock(0))
        val event = TimerEngine.savedEvent(timer, clock(600), completed = true)!!
        assertEquals(60_000, event.durationMs)
        assertEquals(start + 60_000, event.endMs)
    }

    @Test fun `saving while paused preserves time without counting the pause`() {
        val timer = TimerEngine.pause(TimerEngine.start(TimerMode.FOCUS, 25, null, clock(0)), clock(120))
        assertEquals(120_000, TimerEngine.savedEvent(timer, clock(1000), false)!!.durationMs)
    }

    @Test fun `breaks never generate focus events`() {
        val timer = TimerEngine.start(TimerMode.BREAK, 5, "ignored", clock(0))
        assertNull(timer.tagId)
        assertNull(TimerEngine.savedEvent(timer, clock(300), true))
    }

    @Test fun `instant stop does not generate zero duration history`() {
        val timer = TimerEngine.start(TimerMode.FOCUS, 25, null, clock(0))
        assertNull(TimerEngine.savedEvent(timer, clock(0), false))
    }

    @Test fun `remaining time uses elapsed clock when wall clock changes`() {
        val timer = TimerEngine.start(TimerMode.FOCUS, 25, null, clock(0))
        val changed = ClockReading(start - 3_600_000, clock(60).elapsedMs, 7)
        assertEquals(24 * 60_000L, timer.remaining(changed))
    }

    @Test fun `reboot recovery pauses at the last persisted checkpoint`() {
        val timer = TimerEngine.start(TimerMode.FOCUS, 25, null, clock(0))
        val recovered = TimerEngine.recoverAfterReboot(timer, ClockReading(start + 60_000, 500, 8))
        assertTrue(recovered.paused)
        assertEquals(25 * 60_000L, recovered.remainingMs)
        assertEquals(8, recovered.bootCount)
    }

    @Test fun `midnight pause contributes only active time on each date`() {
        val midnight = Instant.parse("2026-12-18T00:00:00Z").toEpochMilli()
        val event = FocusEvent("a", midnight - 600_000, midnight + 600_000, intervals = listOf(
            FocusInterval(midnight - 600_000, midnight - 300_000),
            FocusInterval(midnight + 300_000, midnight + 600_000),
        ))
        val days = History.dailyTotals(listOf(event), LocalDate.parse("2026-12-17"), LocalDate.parse("2026-12-19"), ZoneId.of("UTC"))
        assertEquals(300_000, days.getValue(LocalDate.parse("2026-12-17"))[null])
        assertEquals(300_000, days.getValue(LocalDate.parse("2026-12-18"))[null])
    }

    @Test fun `calendar aggregation respects daylight saving time`() {
        val zone = ZoneId.of("America/New_York")
        val day = LocalDate.parse("2026-03-08")
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val event = FocusEvent("dst", from, to, intervals = listOf(FocusInterval(from, to)))
        assertEquals(23 * 3_600_000L, History.dailyTotals(listOf(event), day, day.plusDays(1), zone).getValue(day)[null])
    }

    @Test fun `backup round trip preserves pauses tags and settings`() {
        val event = TimerEngine.savedEvent(TimerEngine.resume(TimerEngine.pause(
            TimerEngine.start(TimerMode.FOCUS, 25, "tag", clock(0)), clock(120)), clock(300)), clock(360), false)!!
        val backup = Backup(exportedAtMs = clock(400).wallMs,
            tags = listOf(FocusTag("tag", "Reading", 0xFFA9E66F)), events = listOf(event),
            preferences = Preferences(focusMinutes = 40, vibrationEnabled = false))
        assertEquals(backup, History.parseBackup(BackupJson.encodeToString(backup), clock(400).wallMs))
    }

    @Test fun `backup rejects missing tag and unsupported version`() {
        val event = FocusEvent("x", start, start + 1000, "missing", listOf(FocusInterval(start, start + 1000)))
        val backup = Backup(exportedAtMs = start, tags = emptyList(), events = listOf(event), preferences = Preferences())
        assertFailsWith<IllegalArgumentException> { History.parseBackup(BackupJson.encodeToString(backup), start + 10_000) }
        assertFailsWith<IllegalArgumentException> {
            History.parseBackup(BackupJson.encodeToString(backup.copy(formatVersion = 2, events = emptyList())), start + 10_000)
        }
    }

    @Test fun `overlap is rejected but adjacent intervals are accepted`() {
        val first = FocusEvent("a", start, start + 10_000, intervals = listOf(FocusInterval(start, start + 10_000)))
        val overlap = FocusEvent("b", start + 9000, start + 20_000, intervals = listOf(FocusInterval(start + 9000, start + 20_000)))
        assertFailsWith<IllegalArgumentException> { History.validate(emptyList(), listOf(first, overlap), Preferences(), start + 30_000) }
        val adjacent = overlap.copy(startMs = start + 10_000, intervals = listOf(FocusInterval(start + 10_000, start + 20_000)))
        History.validate(emptyList(), listOf(first, adjacent), Preferences(), start + 30_000)
    }
}
