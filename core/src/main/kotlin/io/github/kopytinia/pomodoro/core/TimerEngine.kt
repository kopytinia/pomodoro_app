package io.github.kopytinia.pomodoro.core

/** Pure transitions; storage and alarm delivery share these same rules. */
object TimerEngine {
    fun start(mode: TimerMode, minutes: Int, tagId: String?, clock: ClockReading): ActiveTimer {
        require(minutes in 1..1440)
        return ActiveTimer(
            id = newId(), mode = mode, startedAtMs = clock.wallMs,
            tagId = if (mode == TimerMode.FOCUS) tagId else null,
            plannedMs = minutes * 60_000L, remainingMs = minutes * 60_000L,
            activeWallMs = clock.wallMs, activeElapsedMs = clock.elapsedMs, bootCount = clock.bootCount,
        )
    }

    fun pause(timer: ActiveTimer, clock: ClockReading): ActiveTimer {
        if (timer.paused) return timer
        require(timer.bootCount == clock.bootCount) { "Recover the timer after a phone restart first." }
        val remaining = timer.remaining(clock)
        val consumed = timer.remainingMs - remaining
        val intervals = if (consumed > 0 && timer.mode == TimerMode.FOCUS) timer.intervals +
            FocusInterval(requireNotNull(timer.activeWallMs), requireNotNull(timer.activeWallMs) + consumed)
        else timer.intervals
        return timer.copy(remainingMs = remaining, intervals = intervals, activeWallMs = null, activeElapsedMs = null)
    }

    fun resume(timer: ActiveTimer, clock: ClockReading): ActiveTimer {
        require(timer.paused && timer.remainingMs > 0)
        return timer.copy(activeWallMs = clock.wallMs, activeElapsedMs = clock.elapsedMs, bootCount = clock.bootCount)
    }

    fun savedEvent(timer: ActiveTimer, clock: ClockReading, completed: Boolean): FocusEvent? {
        if (timer.mode == TimerMode.BREAK) return null
        val stopped = pause(timer, clock)
        if (stopped.intervals.isEmpty()) return null
        return FocusEvent(
            id = timer.id, startMs = timer.startedAtMs,
            endMs = maxOf(stopped.intervals.last().endMs, if (completed) stopped.intervals.last().endMs else clock.wallMs),
            tagId = timer.tagId, intervals = stopped.intervals,
            source = if (completed) "timer" else "ended_early",
        )
    }

    /** After reboot only previously persisted intervals are known to be reliable. */
    fun recoverAfterReboot(timer: ActiveTimer, clock: ClockReading): ActiveTimer = timer.copy(
        activeWallMs = null, activeElapsedMs = null, bootCount = clock.bootCount,
    )
}
