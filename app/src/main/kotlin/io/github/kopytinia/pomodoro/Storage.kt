package io.github.kopytinia.pomodoro

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.room.*
import io.github.kopytinia.pomodoro.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString

@Entity(tableName = "tags")
data class TagRow(@PrimaryKey val id: String, val name: String, val color: Long, val archived: Boolean)

@Entity(tableName = "events")
data class EventRow(
    @PrimaryKey val id: String, val startMs: Long, val endMs: Long,
    val tagId: String?, val intervalsJson: String, val source: String,
)

@Entity(tableName = "state")
data class StateRow(@PrimaryKey val key: String, val payload: String)

@Dao
interface PomodoroDao {
    @Query("SELECT * FROM tags ORDER BY name") suspend fun tags(): List<TagRow>
    @Query("SELECT * FROM events ORDER BY startMs DESC") suspend fun events(): List<EventRow>
    @Query("SELECT * FROM state WHERE `key` = :key") suspend fun state(key: String): StateRow?
    @Upsert suspend fun upsertTags(rows: List<TagRow>)
    @Upsert suspend fun upsertEvents(rows: List<EventRow>)
    @Upsert suspend fun upsertState(row: StateRow)
    @Query("DELETE FROM tags WHERE id IN (:ids)") suspend fun deleteTags(ids: List<String>)
    @Query("DELETE FROM events WHERE id IN (:ids)") suspend fun deleteEvents(ids: List<String>)
    @Query("DELETE FROM state WHERE `key` = :key") suspend fun deleteState(key: String)
}

@Database(entities = [TagRow::class, EventRow::class, StateRow::class], version = 1, exportSchema = true)
abstract class PomodoroDatabase : RoomDatabase() {
    abstract fun dao(): PomodoroDao
}

class PomodoroRepository(
    private val context: Context,
    private val database: PomodoroDatabase,
    val alerts: AlertController = TimerAlerts(context),
    private val clockSource: () -> ClockReading = {
        ClockReading(System.currentTimeMillis(), SystemClock.elapsedRealtime(),
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0))
    },
) {
    private val dao = database.dao()
    private val mutex = Mutex()
    private val mutable = MutableStateFlow<AppSnapshot?>(null)
    val snapshot = mutable.asStateFlow()
    val message = MutableStateFlow<String?>(null)
    fun clock() = clockSource()

    suspend fun initialize() = mutex.withLock {
        if (mutable.value != null) return@withLock
        val prefsRow = dao.state("preferences")
        val lastFocusTagRow = dao.state("last_focus_tag")
        var state = if (prefsRow == null) {
            AppSnapshot(tags = listOf(
                FocusTag("reading", "Reading", 0xFFA9E66F),
                FocusTag("working", "Working", 0xFFB6A1FF),
                FocusTag("pet-project", "Pet project", 0xFFFFAB91),
                FocusTag("studying", "Studying", 0xFF7ED7E5),
            ))
        } else {
            AppSnapshot(
                tags = dao.tags().map { FocusTag(it.id, it.name, it.color, it.archived) },
                events = dao.events().map { it.toEvent() },
                preferences = BackupJson.decodeFromString(prefsRow.payload),
                timer = dao.state("timer")?.let { BackupJson.decodeFromString<ActiveTimer>(it.payload) },
                nextMode = dao.state("next_mode")?.let { BackupJson.decodeFromString<TimerMode>(it.payload) } ?: TimerMode.FOCUS,
                completedCycle = dao.state("completed_cycle")?.let { BackupJson.decodeFromString<CompletedCycle>(it.payload) },
                lastFocusTagId = lastFocusTagRow.let { row ->
                    if (row == null) dao.events().firstOrNull()?.tagId else BackupJson.decodeFromString<String?>(row.payload)
                },
            )
        }
        val now = clock()
        val timer = state.timer
        if (timer != null && timer.bootCount != now.bootCount) {
            state = state.copy(timer = TimerEngine.recoverAfterReboot(timer, now))
            message.value = "Phone restarted. Timer paused at its last saved checkpoint; unrecorded time was not counted."
        }
        // Upgrade an already-visible completion alert from versions without a start action.
        // The last-focus-tag key arrived with these controls; only migrate when it is absent.
        if (lastFocusTagRow == null && state.timer == null && state.completedCycle == null && alerts.completionVisible()) {
            state = state.copy(completedCycle = CompletedCycle(newId(), state.nextMode.next()))
        }
        val overdue = state.timer?.takeIf { !it.paused && it.remaining(now) == 0L }
        if (overdue != null) state = finishedState(state, overdue, now, completed = true)
        state = state.canonical()
        persist(null, state)
        mutable.value = state
        alerts.schedule(state.timer, now)
        if (overdue != null) alerts.finished(checkNotNull(state.completedCycle), state.preferences)
        else alerts.refreshCompletion(state.completedCycle, state.preferences)
    }

    private suspend fun persist(old: AppSnapshot?, next: AppSnapshot) = database.withTransaction {
        if (old?.tags != next.tags) {
            val removed = old?.tags.orEmpty().map { it.id } - next.tags.map { it.id }.toSet()
            if (removed.isNotEmpty()) dao.deleteTags(removed)
            dao.upsertTags(next.tags.map { TagRow(it.id, it.name, it.color, it.archived) })
        }
        if (old?.events != next.events) {
            val removed = old?.events.orEmpty().map { it.id } - next.events.map { it.id }.toSet()
            if (removed.isNotEmpty()) dao.deleteEvents(removed)
            dao.upsertEvents(next.events.filter { e -> old?.events?.find { it.id == e.id } != e }
                .map { EventRow(it.id, it.startMs, it.endMs, it.tagId, BackupJson.encodeToString(it.intervals), it.source) })
        }
        if (old?.preferences != next.preferences) dao.upsertState(StateRow("preferences", BackupJson.encodeToString(next.preferences)))
        if (old?.nextMode != next.nextMode) dao.upsertState(StateRow("next_mode", BackupJson.encodeToString(next.nextMode)))
        if (old == null || old.lastFocusTagId != next.lastFocusTagId) {
            dao.upsertState(StateRow("last_focus_tag", BackupJson.encodeToString(next.lastFocusTagId)))
        }
        if (old == null || old.completedCycle != next.completedCycle) {
            if (next.completedCycle == null) dao.deleteState("completed_cycle")
            else dao.upsertState(StateRow("completed_cycle", BackupJson.encodeToString(next.completedCycle)))
        }
        if (old == null || old.timer != next.timer) {
            if (next.timer == null) dao.deleteState("timer")
            else dao.upsertState(StateRow("timer", BackupJson.encodeToString(next.timer)))
        }
    }

    private suspend fun change(block: (AppSnapshot, ClockReading) -> AppSnapshot) = mutex.withLock {
        val old = checkNotNull(mutable.value) { "Data is still loading." }
        val now = clock()
        val next = block(old, now).canonical()
        if (next == old) return@withLock
        History.validate(next.tags, next.events, next.preferences, now.wallMs)
        persist(old, next)
        mutable.value = next
        if (old.timer != next.timer) alerts.schedule(next.timer, now)
        val completed = next.completedCycle
        if (old.completedCycle != completed && completed != null) {
            alerts.finished(completed, next.preferences)
        } else if (old.completedCycle != next.completedCycle || old.preferences != next.preferences) {
            alerts.refreshCompletion(next.completedCycle, next.preferences)
        }
    }

    suspend fun start(mode: TimerMode, tagId: String?, oneTimeMinutes: Int? = null) = change { state, now ->
        require(state.timer == null) { "End the current session first." }
        oneTimeMinutes?.let { DurationDial.requireValid(it, mode) }
        val minutes = oneTimeMinutes ?: if (mode == TimerMode.FOCUS) state.preferences.focusMinutes else state.preferences.breakMinutes
        state.copy(timer = TimerEngine.start(mode, minutes, tagId, now), nextMode = mode,
            completedCycle = null, lastFocusTagId = if (mode == TimerMode.FOCUS) tagId else state.lastFocusTagId)
    }

    /** Consume the completed cycle's token once; an old notification cannot start another timer. */
    suspend fun startNextCycle(expectedId: String) = change { state, now ->
        val completed = state.completedCycle ?: return@change state
        if (state.timer != null || completed.id != expectedId || state.nextMode != completed.mode.next()) return@change state
        val mode = state.nextMode
        val minutes = if (mode == TimerMode.FOCUS) state.preferences.focusMinutes else state.preferences.breakMinutes
        val tagId = state.lastFocusTagId?.takeIf { id -> state.tags.any { it.id == id && !it.archived } }
        state.copy(timer = TimerEngine.start(mode, minutes, tagId, now), completedCycle = null,
            lastFocusTagId = if (mode == TimerMode.FOCUS) tagId else state.lastFocusTagId)
    }

    suspend fun skip() = change { state, _ ->
        require(state.timer == null) { "End the current session first." }
        state.copy(nextMode = state.nextMode.next(), completedCycle = null)
    }

    suspend fun pause() {
        completeIfDue()
        change { state, now -> state.copy(timer = state.timer?.let { TimerEngine.pause(it, now) }) }
    }
    suspend fun resume() = change { state, now -> state.copy(timer = state.timer?.let { TimerEngine.resume(it, now) }) }
    suspend fun discard() = change { state, _ -> state.copy(timer = null, nextMode = state.timer?.mode ?: state.nextMode) }
    suspend fun endAndSave() = change { state, now ->
        val timer = state.timer ?: return@change state
        finishedState(state, timer, now, completed = timer.remaining(now) == 0L)
    }

    /** A notification from an earlier session must never operate on its replacement. */
    suspend fun notificationAction(expectedId: String, action: TimerNotificationAction) {
        change { state, now ->
            val timer = state.timer ?: return@change state
            if (timer.id != expectedId) return@change state
            if (!timer.paused && timer.remaining(now) == 0L) {
                return@change finishedState(state, timer, now, completed = true)
            }
            when (action) {
                TimerNotificationAction.PAUSE -> if (timer.paused) state else state.copy(timer = TimerEngine.pause(timer, now))
                TimerNotificationAction.RESUME -> if (!timer.paused) state else state.copy(timer = TimerEngine.resume(timer, now))
                TimerNotificationAction.SAVE -> finishedState(state, timer, now, completed = false)
                TimerNotificationAction.DISCARD -> state.copy(timer = null, nextMode = timer.mode)
            }
        }
    }

    private fun finishedState(state: AppSnapshot, timer: ActiveTimer, now: ClockReading, completed: Boolean): AppSnapshot {
        val event = TimerEngine.savedEvent(timer, now, completed)
        return state.copy(timer = null, events = if (event == null) state.events else state.events + event, nextMode = timer.mode.next(),
            completedCycle = if (completed) CompletedCycle(timer.id, timer.mode) else null)
    }

    suspend fun completeIfDue(expectedId: String? = null) {
        change { state, now ->
            val timer = state.timer ?: return@change state
            if (expectedId != null && timer.id != expectedId) return@change state
            if (timer.paused || timer.remaining(now) > 0) return@change state
            finishedState(state, timer, now, completed = true)
        }
    }

    suspend fun refreshAlarms() {
        completeIfDue()
        mutex.withLock {
            val state = mutable.value ?: return@withLock
            alerts.schedule(state.timer, clock())
        }
    }

    /** Read and post under the transition lock so a tick cannot overwrite Pause or completion. */
    suspend fun refreshNotification() = mutex.withLock {
        val state = mutable.value ?: return@withLock
        alerts.refreshCountdown(state.timer, clock())
    }

    suspend fun preferences(value: Preferences) = change { state, _ -> state.copy(preferences = value) }
    suspend fun saveTag(value: FocusTag) = change { state, _ -> state.copy(tags = state.tags.filterNot { it.id == value.id } + value) }
    suspend fun saveEvent(value: FocusEvent) = change { state, now ->
        val running = state.timer
        if (running != null) {
            val elapsedEnd = if (running.paused) running.intervals.lastOrNull()?.endMs ?: running.startedAtMs else now.wallMs
            require(value.intervals.none { it.startMs < elapsedEnd && it.endMs > running.startedAtMs }) {
                "End the current timer before adding overlapping history."
            }
        }
        state.copy(events = state.events.filterNot { it.id == value.id } + value)
    }
    suspend fun deleteEvent(id: String) = change { state, _ -> state.copy(events = state.events.filterNot { it.id == id }) }

    suspend fun exportBackup(): String = mutex.withLock {
        val state = checkNotNull(mutable.value)
        BackupJson.encodeToString(Backup(exportedAtMs = clock().wallMs, tags = state.tags, events = state.events, preferences = state.preferences))
    }

    suspend fun restore(backup: Backup) = change { _, now ->
        History.validate(backup.tags, backup.events, backup.preferences, now.wallMs)
        AppSnapshot(backup.tags, backup.events, backup.preferences)
    }

    private fun EventRow.toEvent() = FocusEvent(id, startMs, endMs, tagId, BackupJson.decodeFromString(intervalsJson), source)

    private fun AppSnapshot.canonical() = copy(
        tags = tags.sortedWith(compareBy<FocusTag> { it.name.lowercase(java.util.Locale.ROOT) }.thenBy { it.id }),
        events = events.sortedWith(compareByDescending<FocusEvent> { it.startMs }.thenBy { it.id }),
    )
}
