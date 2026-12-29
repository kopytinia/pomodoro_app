package io.github.kopytinia.pomodoro

import android.content.Context
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kopytinia.pomodoro.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationCountdownTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val start = ClockReading(1_000_000L, 100_000L, 7)

    @Test fun delayedDeliveryCannotMakeNotificationCountBelowZero() {
        val timer = TimerEngine.start(TimerMode.FOCUS, 1, null, start)
        val overdue = start.copy(wallMs = start.wallMs + 194_000, elapsedMs = start.elapsedMs + 194_000)
        assertCountdown(timer, overdue, "00:00")
    }

    @Test fun notificationUsesCeilingSecondsAndPausedTimeStaysFrozen() {
        val timer = TimerEngine.start(TimerMode.FOCUS, 1, null, start)
        val now = start.copy(wallMs = start.wallMs + 1_001, elapsedMs = start.elapsedMs + 1_001)
        assertCountdown(timer, now, "00:59")
        val paused = TimerEngine.pause(timer, now)
        assertCountdown(paused, now.copy(wallMs = now.wallMs + 600_000, elapsedMs = now.elapsedMs + 600_000), "00:59")
    }

    private fun assertCountdown(timer: ActiveTimer, clock: ClockReading, expected: String) {
        // Inflate locally, without posting notifications, scheduling alarms, or starting the user's timer.
        val notification = TimerAlerts(context).foregroundNotification(timer, clock)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = notification.contentView.apply(context, FrameLayout(context))
            val countdown = view.findViewById<TextView>(R.id.notification_countdown)
            assertFalse(countdown is Chronometer)
            val visible = if (timer.paused) view.findViewById<TextView>(R.id.notification_paused_time) else countdown
            assertEquals(View.VISIBLE, visible.visibility)
            assertEquals(expected, visible.text.toString())
        }
    }
}
