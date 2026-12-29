package io.github.kopytinia.pomodoro.core

import kotlin.test.*
import org.junit.Test

class DurationDialTest {
    @Test fun `break dial offers every minute from one to thirty`() {
        val values = (0..1000).map { DurationDial.minutesAtSweep(it * 270f / 1000, TimerMode.BREAK) }.toSet()
        assertEquals((1..30).toSet(), values)
        assertEquals(1, DurationDial.minutesAtSweep(-100f, TimerMode.BREAK))
        assertEquals(30, DurationDial.minutesAtSweep(500f, TimerMode.BREAK))
    }

    @Test fun `break values use their own bounds and one minute snapping`() {
        assertEquals(7, DurationDial.snap(7.4f, TimerMode.BREAK))
        assertEquals(8, DurationDial.snap(7.6f, TimerMode.BREAK))
        assertEquals(1, DurationDial.snap(0f, TimerMode.BREAK))
        assertEquals(30, DurationDial.snap(120f, TimerMode.BREAK))
        DurationDial.requireValid(7, TimerMode.BREAK)
        DurationDial.requireValid(1, TimerMode.BREAK)
        DurationDial.requireValid(30, TimerMode.BREAK)
        assertFailsWith<IllegalArgumentException> { DurationDial.requireValid(31, TimerMode.BREAK) }
        assertFailsWith<IllegalArgumentException> { DurationDial.requireValid(0, TimerMode.BREAK) }
        assertFailsWith<IllegalArgumentException> { DurationDial.requireValid(7, TimerMode.FOCUS) }
    }

    @Test fun `arc offers every five minute value including both endpoints`() {
        val values = (0..1000).map { DurationDial.minutesAtSweep(it * 270f / 1000) }.toSet()
        assertEquals((5..120 step 5).toSet(), values)
        assertEquals(5, DurationDial.minutesAtSweep(-100f))
        assertEquals(120, DurationDial.minutesAtSweep(500f))
    }

    @Test fun `accessibility values snap and clamp to valid durations`() {
        assertEquals(15, DurationDial.snap(13f))
        assertEquals(10, DurationDial.snap(12f))
        assertEquals(5, DurationDial.snap(0f))
        assertEquals(120, DurationDial.snap(150f))
        assertFailsWith<IllegalArgumentException> { DurationDial.snap(Float.NaN) }
        assertFailsWith<IllegalArgumentException> { DurationDial.requireValid(7) }
        assertFailsWith<IllegalArgumentException> { DurationDial.requireValid(125) }
    }

    @Test fun `bottom gap cannot be confused with either endpoint on touch down`() {
        assertEquals(0f, DurationDial.initialSweep(135f))
        assertEquals(270f, DurationDial.initialSweep(45f))
        assertEquals(270f, DurationDial.initialSweep(405f))
        assertNull(DurationDial.initialSweep(90f))
    }

    @Test fun `clockwise drag through twelve oclock does not jump backwards`() {
        assertEquals(20f, DurationDial.angleDelta(350f, 10f))
        assertEquals(-20f, DurationDial.angleDelta(10f, 350f))
        val before = DurationDial.minutesAtSweep(215f)
        val after = DurationDial.minutesAtSweep(215f + DurationDial.angleDelta(350f, 10f))
        assertTrue(after > before)
    }

    @Test fun `dragging beyond the end stays at two hours until returning`() {
        assertEquals(120, DurationDial.minutesAtSweep(270f))
        assertEquals(120, DurationDial.minutesAtSweep(310f))
        assertEquals(120, DurationDial.minutesAtSweep(280f))
        assertTrue(DurationDial.minutesAtSweep(250f) < 120)
    }
}
