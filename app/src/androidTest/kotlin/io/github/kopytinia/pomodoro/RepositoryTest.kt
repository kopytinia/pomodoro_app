package io.github.kopytinia.pomodoro

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kopytinia.pomodoro.core.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private lateinit var context: Context
    private lateinit var database: PomodoroDatabase
    private lateinit var repository: PomodoroRepository
    private val base = Instant.parse("2026-12-17T09:00:00Z").toEpochMilli()
    private var seconds = 0L
    private val alerts = FakeAlerts()
    private fun clock() = ClockReading(base + seconds * 1000, 100_000 + seconds * 1000, 7)
    private fun newRepository() = PomodoroRepository(context, database, alerts, ::clock)

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PomodoroDatabase::class.java).build()
        repository = newRepository()
        runBlocking { repository.initialize() }
    }
    @After fun close() { database.close() }

    @Test fun pausedSessionSurvivesRepositoryRecreation() = runBlocking {
        repository.start(TimerMode.FOCUS, "reading")
        seconds = 120
        repository.pause()
        repository = newRepository()
        repository.initialize()
        assertTrue(repository.snapshot.value!!.timer!!.paused)
        seconds = 600
        repository.resume()
        seconds = 660
        repository.endAndSave()
        val saved = repository.snapshot.value!!.events.single()
        assertEquals(180_000L, saved.durationMs)
        assertEquals(2, saved.intervals.size)
        val reloaded = newRepository()
        reloaded.initialize()
        assertEquals(saved, reloaded.snapshot.value!!.events.single())
        assertNull(reloaded.snapshot.value!!.timer)
    }

    @Test fun concurrentCompletionSavesAndAlertsOnlyOnce() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 1))
        repository.start(TimerMode.FOCUS, null)
        val id = repository.snapshot.value!!.timer!!.id
        seconds = 90
        coroutineScope { repeat(10) { launch(Dispatchers.Default) { repository.completeIfDue(id) } } }
        assertEquals(1, repository.snapshot.value!!.events.size)
        assertEquals(60_000L, repository.snapshot.value!!.events.single().durationMs)
        assertEquals(1, alerts.completions.size)
        assertNull(repository.snapshot.value!!.timer)
    }

    @Test fun discardedSessionIgnoresLateAlarm() = runBlocking {
        repository.start(TimerMode.FOCUS, null)
        val id = repository.snapshot.value!!.timer!!.id
        seconds = 60
        repository.pause()
        repository.discard()
        seconds = 3600
        repository.completeIfDue(id)
        assertTrue(repository.snapshot.value!!.events.isEmpty())
        assertTrue(alerts.completions.isEmpty())
    }

    @Test fun invalidRestoreLeavesDatabaseUnchanged() = runBlocking {
        val original = repository.snapshot.value!!
        val invalid = Backup(exportedAtMs = base, tags = emptyList(), preferences = Preferences(), events = listOf(
            FocusEvent("bad", base - 60_000, base, "missing-tag", listOf(FocusInterval(base - 60_000, base)))
        ))
        try { repository.restore(invalid); fail("Invalid restore should fail") }
        catch (_: IllegalArgumentException) { }
        val reloaded = newRepository()
        reloaded.initialize()
        assertEquals(original, reloaded.snapshot.value)
    }

    @Test fun backupRestorePreservesHistoryAndCancelsActiveTimer() = runBlocking {
        repository.start(TimerMode.FOCUS, "reading")
        seconds = 120
        repository.endAndSave()
        repository.saveTag(repository.snapshot.value!!.tags.first { it.id == "reading" }.copy(archived = true))
        val backup = History.parseBackup(repository.exportBackup(), clock().wallMs)
        repository.start(TimerMode.BREAK, null)
        repository.restore(backup)
        val reloaded = newRepository()
        reloaded.initialize()
        assertEquals(backup.events, reloaded.snapshot.value!!.events)
        assertEquals(backup.preferences, reloaded.snapshot.value!!.preferences)
        assertTrue(reloaded.snapshot.value!!.tags.first { it.id == "reading" }.archived)
        assertNull(reloaded.snapshot.value!!.timer)
    }

    @Test fun oneTimeFocusDurationIsConsumedWithoutChangingDefaults() = runBlocking {
        val defaults = repository.snapshot.value!!.preferences
        repository.start(TimerMode.FOCUS, "reading", oneTimeMinutes = 5)
        assertEquals(300_000L, repository.snapshot.value!!.timer!!.plannedMs)
        assertEquals(defaults, repository.snapshot.value!!.preferences)
        seconds = 300
        repository.completeIfDue()
        assertEquals(300_000L, repository.snapshot.value!!.events.single().durationMs)
        repository.start(TimerMode.FOCUS, null)
        assertEquals(defaults.focusMinutes * 60_000L, repository.snapshot.value!!.timer!!.plannedMs)
    }

    @Test fun oneTimeBreakDurationDoesNotBecomeTheNextDefault() = runBlocking {
        repository.start(TimerMode.BREAK, null, oneTimeMinutes = 15)
        assertEquals(900_000L, repository.snapshot.value!!.timer!!.plannedMs)
        assertEquals(5, repository.snapshot.value!!.preferences.breakMinutes)
        repository.discard()
        repository.start(TimerMode.BREAK, null)
        assertEquals(300_000L, repository.snapshot.value!!.timer!!.plannedMs)
        assertTrue(repository.snapshot.value!!.events.isEmpty())
    }

    @Test fun invalidOneTimeDurationsLeaveTheTimerAndPreferencesAlone() = runBlocking {
        val before = repository.snapshot.value
        for (invalid in listOf(0, 4, 7, 121, 125)) {
            try { repository.start(TimerMode.FOCUS, null, invalid); fail("Invalid override should fail") }
            catch (_: IllegalArgumentException) { }
            assertEquals(before, repository.snapshot.value)
        }
    }

    @Test fun savedDurationsOutsideTheDialRangeStillWorkWithoutAnOverride() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 3, breakMinutes = 150))
        repository.start(TimerMode.FOCUS, null)
        assertEquals(180_000L, repository.snapshot.value!!.timer!!.plannedMs)
        repository.discard()
        repository.start(TimerMode.BREAK, null)
        assertEquals(9_000_000L, repository.snapshot.value!!.timer!!.plannedMs)
    }

    @Test fun skipPersistsTheNextModeWithoutRecordingTime() = runBlocking {
        val preferences = repository.snapshot.value!!.preferences
        repository.skip()
        assertEquals(TimerMode.BREAK, repository.snapshot.value!!.nextMode)
        assertNull(repository.snapshot.value!!.timer)
        val reloaded = newRepository()
        reloaded.initialize()
        assertEquals(TimerMode.BREAK, reloaded.snapshot.value!!.nextMode)
        reloaded.skip()
        assertEquals(TimerMode.FOCUS, reloaded.snapshot.value!!.nextMode)
        assertEquals(preferences, reloaded.snapshot.value!!.preferences)
        assertTrue(reloaded.snapshot.value!!.events.isEmpty())
    }

    @Test fun saveContinuesToBreakThenBackToFocusWithoutAutomaticStarts() = runBlocking {
        repository.start(TimerMode.FOCUS, "reading")
        seconds = 120
        repository.endAndSave()
        assertEquals(TimerMode.BREAK, repository.snapshot.value!!.nextMode)
        assertNull(repository.snapshot.value!!.timer)
        assertEquals(120_000L, repository.snapshot.value!!.events.single().durationMs)
        val reloaded = newRepository()
        reloaded.initialize()
        assertEquals(TimerMode.BREAK, reloaded.snapshot.value!!.nextMode)
        reloaded.start(TimerMode.BREAK, null)
        seconds = 150
        reloaded.pause()
        assertTrue(reloaded.snapshot.value!!.timer!!.paused)
        assertEquals(270_000L, reloaded.snapshot.value!!.timer!!.remainingMs)
        seconds = 180
        reloaded.resume()
        seconds = 210
        reloaded.endAndSave()
        assertEquals(TimerMode.FOCUS, reloaded.snapshot.value!!.nextMode)
        assertNull(reloaded.snapshot.value!!.timer)
        assertEquals(1, reloaded.snapshot.value!!.events.size)
    }

    @Test fun discardStaysInTheCurrentModeAndRecordsNothing() = runBlocking {
        repository.start(TimerMode.FOCUS, null)
        seconds = 60
        repository.discard()
        assertEquals(TimerMode.FOCUS, repository.snapshot.value!!.nextMode)
        repository.skip()
        repository.start(TimerMode.BREAK, null)
        seconds = 90
        repository.pause()
        repository.discard()
        assertEquals(TimerMode.BREAK, repository.snapshot.value!!.nextMode)
        assertNull(repository.snapshot.value!!.timer)
        assertTrue(repository.snapshot.value!!.events.isEmpty())
    }

    @Test fun breakOverrideAcceptsOneMinuteAndSevenButRejectsMoreThanThirty() = runBlocking {
        repository.start(TimerMode.BREAK, null, oneTimeMinutes = 1)
        assertEquals(60_000L, repository.snapshot.value!!.timer!!.plannedMs)
        repository.discard()
        repository.start(TimerMode.BREAK, null, oneTimeMinutes = 7)
        assertEquals(420_000L, repository.snapshot.value!!.timer!!.plannedMs)
        assertEquals(5, repository.snapshot.value!!.preferences.breakMinutes)
        repository.discard()
        val before = repository.snapshot.value
        for (invalid in listOf(-1, 0, 31, 120)) {
            try { repository.start(TimerMode.BREAK, null, invalid); fail("Invalid break override should fail") }
            catch (_: IllegalArgumentException) { }
            assertEquals(before, repository.snapshot.value)
        }
    }

    @Test fun skipCannotDiscardAnActiveTimer() = runBlocking {
        repository.start(TimerMode.FOCUS, null)
        val before = repository.snapshot.value
        try { repository.skip(); fail("Skip must not replace an active timer") }
        catch (_: IllegalArgumentException) { }
        assertEquals(before, repository.snapshot.value)
    }

    @Test fun notificationPauseResumeAndSaveExcludePausedTime() = runBlocking {
        repository.start(TimerMode.FOCUS, "reading")
        val id = repository.snapshot.value!!.timer!!.id
        seconds = 60
        repository.notificationAction(id, TimerNotificationAction.PAUSE)
        assertTrue(repository.snapshot.value!!.timer!!.paused)
        val paused = repository.snapshot.value
        repository.notificationAction(id, TimerNotificationAction.PAUSE)
        assertEquals(paused, repository.snapshot.value)
        seconds = 300
        repository.notificationAction(id, TimerNotificationAction.RESUME)
        repository.notificationAction(id, TimerNotificationAction.RESUME)
        seconds = 360
        repository.notificationAction(id, TimerNotificationAction.SAVE)
        assertNull(repository.snapshot.value!!.timer)
        assertEquals(TimerMode.BREAK, repository.snapshot.value!!.nextMode)
        assertEquals(120_000L, repository.snapshot.value!!.events.single().durationMs)
        assertEquals(2, repository.snapshot.value!!.events.single().intervals.size)
    }

    @Test fun staleNotificationActionsCannotChangeANewerSession() = runBlocking {
        repository.start(TimerMode.FOCUS, null)
        val oldId = repository.snapshot.value!!.timer!!.id
        repository.discard()
        repository.start(TimerMode.BREAK, null)
        val next = repository.snapshot.value
        for (action in TimerNotificationAction.entries) repository.notificationAction(oldId, action)
        assertEquals(next, repository.snapshot.value)
    }

    @Test fun concurrentNotificationSavesRecordOnlyOneEvent() = runBlocking {
        repository.start(TimerMode.FOCUS, null)
        val id = repository.snapshot.value!!.timer!!.id
        seconds = 90
        coroutineScope { repeat(10) { launch(Dispatchers.Default) { repository.notificationAction(id, TimerNotificationAction.SAVE) } } }
        assertEquals(90_000L, repository.snapshot.value!!.events.single().durationMs)
        assertNull(repository.snapshot.value!!.timer)
        assertEquals(TimerMode.BREAK, repository.snapshot.value!!.nextMode)
    }

    @Test fun notificationDiscardAfterRepositoryReloadLeavesNoHistory() = runBlocking {
        repository.start(TimerMode.FOCUS, null)
        val id = repository.snapshot.value!!.timer!!.id
        seconds = 30
        val reloaded = newRepository()
        reloaded.initialize()
        reloaded.notificationAction(id, TimerNotificationAction.DISCARD)
        reloaded.completeIfDue(id)
        assertNull(reloaded.snapshot.value!!.timer)
        assertEquals(TimerMode.FOCUS, reloaded.snapshot.value!!.nextMode)
        assertTrue(reloaded.snapshot.value!!.events.isEmpty())
    }

    @Test fun notificationAtDeadlineCompletesOnlyOnceAndKeepsManualStart() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 1))
        repository.start(TimerMode.FOCUS, null)
        val id = repository.snapshot.value!!.timer!!.id
        seconds = 90
        repository.notificationAction(id, TimerNotificationAction.PAUSE)
        repository.completeIfDue(id)
        repository.notificationAction(id, TimerNotificationAction.SAVE)
        assertEquals(60_000L, repository.snapshot.value!!.events.single().durationMs)
        assertEquals(listOf(TimerMode.FOCUS), alerts.completions)
        assertNull(repository.snapshot.value!!.timer)
        assertEquals(TimerMode.BREAK, repository.snapshot.value!!.nextMode)
    }

    @Test fun completionNotificationStartsBothModesManuallyWithSavedDurationsAndTag() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 1, breakMinutes = 2))
        repository.start(TimerMode.FOCUS, "reading")
        seconds = 60
        repository.completeIfDue()
        val focus = repository.snapshot.value!!.completedCycle!!
        seconds = 600 // Waiting after completion must not count as focus or break.
        assertNull(repository.snapshot.value!!.timer)
        repository.startNextCycle(focus.id)
        val breakTimer = repository.snapshot.value!!.timer!!
        assertEquals(TimerMode.BREAK, breakTimer.mode)
        assertEquals(clock().wallMs, breakTimer.startedAtMs)
        assertEquals(120_000L, breakTimer.plannedMs)
        assertNull(repository.snapshot.value!!.completedCycle)
        seconds = 720
        repository.completeIfDue()
        assertNull(repository.snapshot.value!!.timer)
        repository.startNextCycle(repository.snapshot.value!!.completedCycle!!.id)
        val focusTimer = repository.snapshot.value!!.timer!!
        assertEquals(TimerMode.FOCUS, focusTimer.mode)
        assertEquals(60_000L, focusTimer.plannedMs)
        assertEquals("reading", focusTimer.tagId)
        assertEquals(1, repository.snapshot.value!!.events.size)
        assertEquals(60_000L, repository.snapshot.value!!.events.single().durationMs)
    }

    @Test fun completedCycleSurvivesProcessRecreationAndConcurrentStartsConsumeItOnce() = runBlocking {
        repository.preferences(Preferences(breakMinutes = 1))
        repository.start(TimerMode.BREAK, null)
        seconds = 60
        repository.completeIfDue()
        val completed = repository.snapshot.value!!.completedCycle!!
        val reloaded = newRepository()
        reloaded.initialize()
        assertEquals(completed, reloaded.snapshot.value!!.completedCycle)
        coroutineScope { repeat(10) { launch(Dispatchers.Default) { reloaded.startNextCycle(completed.id) } } }
        val started = reloaded.snapshot.value!!
        assertEquals(TimerMode.FOCUS, started.timer!!.mode)
        assertNull(started.completedCycle)
        reloaded.startNextCycle(completed.id)
        assertEquals(started, reloaded.snapshot.value)
        assertEquals(1, alerts.completions.size)
    }

    @Test fun skipInvalidatesCompletionEvenAfterSwitchingBackToTheSameMode() = runBlocking {
        repository.preferences(Preferences(breakMinutes = 1))
        repository.start(TimerMode.BREAK, null)
        seconds = 60
        repository.completeIfDue()
        val id = repository.snapshot.value!!.completedCycle!!.id
        repository.skip()
        repository.skip()
        val idle = repository.snapshot.value
        repository.startNextCycle(id)
        assertEquals(idle, repository.snapshot.value)
        assertNull(repository.snapshot.value!!.timer)
        assertNull(alerts.refreshed.last())
    }

    @Test fun staleCompletionCannotReplaceANewSessionOrRestartAfterDiscard() = runBlocking {
        repository.preferences(Preferences(breakMinutes = 1))
        repository.start(TimerMode.BREAK, null)
        seconds = 60
        repository.completeIfDue()
        val id = repository.snapshot.value!!.completedCycle!!.id
        repository.start(TimerMode.FOCUS, "working")
        val active = repository.snapshot.value
        repository.startNextCycle(id)
        assertEquals(active, repository.snapshot.value)
        repository.discard()
        repository.startNextCycle(id)
        assertNull(repository.snapshot.value!!.timer)
    }

    @Test fun nextFocusUsesUpdatedPreferencesAndSkipsArchivedTag() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 1, breakMinutes = 1))
        repository.start(TimerMode.FOCUS, "reading")
        seconds = 60
        repository.completeIfDue()
        repository.startNextCycle(repository.snapshot.value!!.completedCycle!!.id)
        seconds = 120
        repository.completeIfDue()
        val id = repository.snapshot.value!!.completedCycle!!.id
        repository.preferences(Preferences(focusMinutes = 40))
        repository.saveTag(repository.snapshot.value!!.tags.first { it.id == "reading" }.copy(archived = true))
        repository.startNextCycle(id)
        assertEquals(2_400_000L, repository.snapshot.value!!.timer!!.plannedMs)
        assertNull(repository.snapshot.value!!.timer!!.tagId)
    }

    @Test fun untaggedFocusRemainsUntaggedAfterReloadInsteadOfReusingAnOlderTag() = runBlocking {
        repository.start(TimerMode.FOCUS, "reading")
        seconds = 30
        repository.endAndSave()
        repository.start(TimerMode.FOCUS, null)
        repository.discard()
        val reloaded = newRepository()
        reloaded.initialize()
        assertNull(reloaded.snapshot.value!!.lastFocusTagId)
    }

    @Test fun restoreInvalidatesCompletionWithoutExportingItsStartToken() = runBlocking {
        repository.preferences(Preferences(breakMinutes = 1))
        repository.start(TimerMode.BREAK, null)
        seconds = 60
        repository.completeIfDue()
        val id = repository.snapshot.value!!.completedCycle!!.id
        val backupText = repository.exportBackup()
        assertFalse(backupText.contains(id))
        repository.restore(History.parseBackup(backupText, clock().wallMs))
        repository.startNextCycle(id)
        assertNull(repository.snapshot.value!!.timer)
        assertNull(repository.snapshot.value!!.completedCycle)
    }

    @Test fun upgradeAddsControlsToExistingCompletionWithoutReplayingItsAlert() = runBlocking {
        repository.skip() // Previous version left an idle break after finishing focus.
        database.dao().deleteState("last_focus_tag") // This key did not exist before notification starts.
        val before = repository.snapshot.value!!
        alerts.visibleCompletion = true
        val reloaded = newRepository()
        reloaded.initialize()
        val cycle = reloaded.snapshot.value!!.completedCycle!!
        assertEquals(TimerMode.FOCUS, cycle.mode)
        assertEquals(before.events, reloaded.snapshot.value!!.events)
        assertTrue(alerts.completions.isEmpty())
        assertEquals(cycle, alerts.refreshed.last())
        reloaded.startNextCycle(cycle.id)
        assertEquals(TimerMode.BREAK, reloaded.snapshot.value!!.timer!!.mode)
    }

    @Test fun obsoleteVisibleCompletionCannotRearmAfterANewTimerWasDiscarded() = runBlocking {
        repository.preferences(Preferences(breakMinutes = 1))
        repository.start(TimerMode.BREAK, null)
        seconds = 60
        repository.completeIfDue()
        val id = repository.snapshot.value!!.completedCycle!!.id
        repository.start(TimerMode.FOCUS, null)
        repository.discard()
        alerts.visibleCompletion = true // Simulate a host notification surviving process death.
        val reloaded = newRepository()
        reloaded.initialize()
        assertNull(reloaded.snapshot.value!!.completedCycle)
        reloaded.startNextCycle(id)
        assertNull(reloaded.snapshot.value!!.timer)
        assertFalse(alerts.visibleCompletion)
    }

    @Test fun coldStartFinishesAnOverdueFocusBeforeSchedulingItsNotification() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 1))
        repository.start(TimerMode.FOCUS, "reading")
        val id = repository.snapshot.value!!.timer!!.id
        alerts.scheduled.clear()
        seconds = 600
        val reloaded = newRepository()
        reloaded.initialize()
        assertNull(reloaded.snapshot.value!!.timer)
        assertEquals(id, reloaded.snapshot.value!!.completedCycle!!.id)
        assertEquals(TimerMode.BREAK, reloaded.snapshot.value!!.nextMode)
        assertEquals(60_000L, reloaded.snapshot.value!!.events.single().durationMs)
        assertEquals(listOf<ActiveTimer?>(null), alerts.scheduled)
        reloaded.completeIfDue(id)
        val again = newRepository()
        again.initialize()
        assertEquals(1, again.snapshot.value!!.events.size)
        assertEquals(listOf(TimerMode.FOCUS), alerts.completions)
    }

    @Test fun coldStartFinishesAnOverdueBreakWithoutAddingFocusHistory() = runBlocking {
        repository.preferences(Preferences(breakMinutes = 1))
        repository.start(TimerMode.BREAK, null)
        seconds = 600
        val reloaded = newRepository()
        reloaded.initialize()
        assertNull(reloaded.snapshot.value!!.timer)
        assertEquals(TimerMode.FOCUS, reloaded.snapshot.value!!.nextMode)
        assertTrue(reloaded.snapshot.value!!.events.isEmpty())
        assertEquals(listOf(TimerMode.BREAK), alerts.completions)
    }

    @Test fun pausedTimerIsNotCompletedByColdStartOrAlarmRefresh() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 1))
        repository.start(TimerMode.FOCUS, "reading")
        seconds = 30
        repository.pause()
        seconds = 600
        val reloaded = newRepository()
        reloaded.initialize()
        reloaded.refreshAlarms()
        assertTrue(reloaded.snapshot.value!!.timer!!.paused)
        assertEquals(30_000L, reloaded.snapshot.value!!.timer!!.remainingMs)
        assertTrue(reloaded.snapshot.value!!.events.isEmpty())
        assertTrue(alerts.completions.isEmpty())
    }

    @Test fun refreshingAlarmsCompletesOverdueTimeInsteadOfRearmingIt() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 1))
        repository.start(TimerMode.FOCUS, null)
        alerts.scheduled.clear()
        seconds = 600
        repository.refreshAlarms()
        assertNull(repository.snapshot.value!!.timer)
        assertTrue(alerts.scheduled.all { it == null })
        assertEquals(60_000L, repository.snapshot.value!!.events.single().durationMs)
        assertEquals(1, alerts.completions.size)
    }

    @Test fun concurrentNotificationRefreshCannotRepostTheTimerAfterCompletion() = runBlocking {
        repository.preferences(Preferences(focusMinutes = 1))
        repository.start(TimerMode.FOCUS, null)
        seconds = 600
        coroutineScope {
            repeat(10) {
                launch(Dispatchers.Default) { repository.completeIfDue() }
                launch(Dispatchers.Default) { repository.refreshNotification() }
            }
        }
        repository.refreshNotification()
        assertNull(alerts.countdowns.last())
        assertNull(repository.snapshot.value!!.timer)
        assertEquals(60_000L, repository.snapshot.value!!.events.single().durationMs)
        assertEquals(1, alerts.completions.size)
    }

    private class FakeAlerts : AlertController {
        val completions = mutableListOf<TimerMode>()
        val refreshed = mutableListOf<CompletedCycle?>()
        var visibleCompletion = false
        val scheduled = mutableListOf<ActiveTimer?>()
        val countdowns = mutableListOf<ActiveTimer?>()
        override fun preciseAllowed() = true
        override fun schedule(timer: ActiveTimer?, clock: ClockReading) {
            scheduled.add(timer)
            if (timer != null) visibleCompletion = false
        }
        override fun refreshCountdown(timer: ActiveTimer?, clock: ClockReading) { countdowns.add(timer) }
        override fun finished(cycle: CompletedCycle, preferences: Preferences) { completions.add(cycle.mode); visibleCompletion = true }
        override fun completionVisible() = visibleCompletion
        override fun refreshCompletion(cycle: CompletedCycle?, preferences: Preferences) {
            refreshed.add(cycle)
            if (cycle == null) visibleCompletion = false
        }
    }
}
