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

    fun requireValid(minutes: Int) {
        require(minutes in MIN_MINUTES..MAX_MINUTES && minutes % STEP_MINUTES == 0) {
            "One-time durations must be 5–120 minutes in 5-minute steps."
        }
    }

    fun snap(minutes: Float): Int {
        require(minutes.isFinite())
        return (minutes.coerceIn(MIN_MINUTES.toFloat(), MAX_MINUTES.toFloat()) / STEP_MINUTES)
            .roundToInt() * STEP_MINUTES
    }

    fun fraction(minutes: Int): Float =
        ((minutes - MIN_MINUTES).toFloat() / (MAX_MINUTES - MIN_MINUTES)).coerceIn(0f, 1f)

    fun minutesAtSweep(sweep: Float): Int = MIN_MINUTES +
        (sweep.coerceIn(0f, SWEEP_ANGLE) / SWEEP_ANGLE * INTERVALS).roundToInt() * STEP_MINUTES

    /** Null denotes the gap between the endpoints, where a swipe can pass through. */
    fun initialSweep(angle: Float): Float? {
        val relative = ((angle - START_ANGLE) % 360f + 360f) % 360f
        return relative.takeIf { it <= SWEEP_ANGLE }
    }

    /** Unwrap the angle at 0 degrees so dragging clockwise never jumps backwards. */
    fun angleDelta(previous: Float, current: Float): Float =
        ((current - previous + 540f) % 360f) - 180f
}
