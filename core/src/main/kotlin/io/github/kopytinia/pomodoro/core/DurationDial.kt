package io.github.kopytinia.pomodoro.core

import kotlin.math.roundToInt

/** Range and geometry shared by the circular picker and one-session overrides. */
object DurationDial {
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 120
    const val STEP_MINUTES = 5
    const val START_ANGLE = 135f
    const val SWEEP_ANGLE = 270f
    const val INTERVALS = (MAX_MINUTES - MIN_MINUTES) / STEP_MINUTES

    data class Range(val minMinutes: Int, val maxMinutes: Int, val stepMinutes: Int) {
        val intervals: Int get() = (maxMinutes - minMinutes) / stepMinutes
        fun contains(minutes: Int) = minutes in minMinutes..maxMinutes && (minutes - minMinutes) % stepMinutes == 0
    }
    private val focusRange = Range(MIN_MINUTES, MAX_MINUTES, STEP_MINUTES)
    private val breakRange = Range(5, 30, 1)
    fun range(mode: TimerMode) = if (mode == TimerMode.FOCUS) focusRange else breakRange

    fun requireValid(minutes: Int, mode: TimerMode = TimerMode.FOCUS) {
        val range = range(mode)
        require(range.contains(minutes)) {
            "One-time durations must be ${range.minMinutes}–${range.maxMinutes} minutes in ${range.stepMinutes}-minute steps."
        }
    }

    fun snap(minutes: Float, mode: TimerMode = TimerMode.FOCUS): Int {
        require(minutes.isFinite())
        val range = range(mode)
        return range.minMinutes + ((minutes.coerceIn(range.minMinutes.toFloat(), range.maxMinutes.toFloat()) - range.minMinutes) / range.stepMinutes)
            .roundToInt() * range.stepMinutes
    }

    fun fraction(minutes: Int, mode: TimerMode = TimerMode.FOCUS): Float {
        val range = range(mode)
        return ((minutes - range.minMinutes).toFloat() / (range.maxMinutes - range.minMinutes)).coerceIn(0f, 1f)
    }

    fun minutesAtSweep(sweep: Float, mode: TimerMode = TimerMode.FOCUS): Int {
        val range = range(mode)
        return range.minMinutes + (sweep.coerceIn(0f, SWEEP_ANGLE) / SWEEP_ANGLE * range.intervals).roundToInt() * range.stepMinutes
    }

    /** Null denotes the gap between the endpoints, where a swipe can pass through. */
    fun initialSweep(angle: Float): Float? {
        val relative = ((angle - START_ANGLE) % 360f + 360f) % 360f
        return relative.takeIf { it <= SWEEP_ANGLE }
    }

    /** Unwrap the angle at 0 degrees so dragging clockwise never jumps backwards. */
    fun angleDelta(previous: Float, current: Float): Float =
        ((current - previous + 540f) % 360f) - 180f
}
