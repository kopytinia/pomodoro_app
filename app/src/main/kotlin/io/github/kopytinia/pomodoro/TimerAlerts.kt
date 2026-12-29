package io.github.kopytinia.pomodoro

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.kopytinia.pomodoro.core.*
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

interface AlertController {
    fun preciseAllowed(): Boolean
    fun schedule(timer: ActiveTimer?, clock: ClockReading)
    fun finished(cycle: CompletedCycle, preferences: Preferences)
    fun completionVisible(): Boolean = false
    fun refreshCompletion(cycle: CompletedCycle?, preferences: Preferences) = Unit
    fun refreshCountdown(timer: ActiveTimer?, clock: ClockReading) = Unit
}

enum class TimerNotificationAction { PAUSE, RESUME, SAVE, DISCARD }

class TimerAlerts(private val context: Context) : AlertController {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val icons = ConcurrentHashMap<Pair<Int, Int>, Bitmap>()
    override fun preciseAllowed(): Boolean = alarms.canScheduleExactAlarms()
    private fun alarmIntent(id: String) = PendingIntent.getBroadcast(context, 1,
        Intent(context, TimerReceiver::class.java)
            .setData(Uri.Builder().scheme("pomodoro").authority("deadline").appendPath(id).build())
            .putExtra("timer_id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    override fun schedule(timer: ActiveTimer?, clock: ClockReading) {
        ongoing(timer, clock)
        // This app owns only the current countdown alarm. Also retire the legacy shared PendingIntent.
        alarms.cancelAll()
        if (timer == null || timer.paused) return
        val trigger = clock.elapsedMs + timer.remaining(clock)
        val pending = alarmIntent(timer.id)
        try {
            if (preciseAllowed()) alarms.setAlarmClock(
                AlarmManager.AlarmClockInfo(clock.wallMs + timer.remaining(clock), openIntent()), pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
        } catch (_: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
        }
        try {
            ContextCompat.startForegroundService(context, Intent(context, TimerForegroundService::class.java))
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w("Pomodoro", "Background timer service could not start; completion alarm remains scheduled", e)
        }
    }

    private fun openIntent() = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    override fun refreshCountdown(timer: ActiveTimer?, clock: ClockReading) = ongoing(timer, clock)

    private fun ongoing(timer: ActiveTimer?, clock: ClockReading) {
        if (timer == null) {
            notifications.cancel(1)
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        notifications.cancel(2)
        notifications.notify(1, foregroundNotification(timer, clock))
    }

    fun foregroundNotification(timer: ActiveTimer?, clock: ClockReading): Notification {
        notifications.createNotificationChannel(NotificationChannel("timer_controls", "Timer controls", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Countdown and controls for the current focus session or break"
            setSound(null, null)
            enableVibration(false)
        })
        if (timer == null) return NotificationCompat.Builder(context, "timer_controls")
            .setSmallIcon(R.drawable.ic_timer_notification).setContentTitle("Timer")
            .setContentIntent(openIntent()).setOngoing(true).setSilent(true).build()
        val modeName = if (timer.mode == TimerMode.FOCUS) "Focus" else "Break"
        val remaining = timer.remaining(clock)
        val seconds = (remaining + 999) / 1000
        return NotificationCompat.Builder(context, "timer_controls")
            .setSmallIcon(R.drawable.ic_timer_notification)
            .setContentTitle(if (timer.paused) "$modeName paused" else modeName)
            .setContentText(if (timer.paused) "%02d:%02d remaining".format(seconds / 60, seconds % 60) else "${timer.plannedMs / 60_000L} min timer")
            .setContentIntent(openIntent())
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setAllowSystemGeneratedContextualActions(false)
            .setShowWhen(false)
            .setWhen(clock.wallMs + remaining)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(controlViews(timer, clock))
            .setCustomBigContentView(controlViews(timer, clock))
            .build()
    }

    private fun controlViews(timer: ActiveTimer, clock: ClockReading) = RemoteViews(context.packageName, R.layout.notification_timer).apply {
        val modeName = if (timer.mode == TimerMode.FOCUS) "Focus" else "Break"
        val remaining = timer.remaining(clock)
        val seconds = (remaining + 999) / 1000
        setTextViewText(R.id.notification_mode, if (timer.paused) "$modeName paused" else modeName)
        // A system Chronometer keeps ticking below zero if the app is suspended.
        // Publish clamped remaining time; the foreground service refreshes it while visible.
        setTextViewText(R.id.notification_countdown, "%02d:%02d".format(seconds / 60, seconds % 60))
        setViewVisibility(R.id.notification_countdown, if (timer.paused) View.GONE else View.VISIBLE)
        setTextViewText(R.id.notification_paused_time, "%02d:%02d".format(seconds / 60, seconds % 60))
        setViewVisibility(R.id.notification_paused_time, if (timer.paused) View.VISIBLE else View.GONE)
        // Send the current vector artwork explicitly at one size and density,
        // rather than relying on images from the host's inflated XML layout.
        setImageViewBitmap(R.id.notification_pause_resume, controlIcon(if (timer.paused) R.drawable.ic_notification_resume else R.drawable.ic_notification_pause))
        setImageViewBitmap(R.id.notification_save, controlIcon(R.drawable.ic_notification_save))
        setImageViewBitmap(R.id.notification_discard, controlIcon(R.drawable.ic_notification_discard))
        setContentDescription(R.id.notification_pause_resume, if (timer.paused) "Resume" else "Pause")
        setContentDescription(R.id.notification_save, if (timer.mode == TimerMode.FOCUS) "Save and continue to break" else "Finish break")
        setContentDescription(R.id.notification_discard, "Discard session")
        setOnClickPendingIntent(R.id.notification_pause_resume,
            actionIntent(timer, if (timer.paused) TimerNotificationAction.RESUME else TimerNotificationAction.PAUSE))
        setOnClickPendingIntent(R.id.notification_save, actionIntent(timer, TimerNotificationAction.SAVE))
        setOnClickPendingIntent(R.id.notification_discard, actionIntent(timer, TimerNotificationAction.DISCARD))
    }

    private fun controlIcon(resourceId: Int): Bitmap {
        val metrics = context.resources.displayMetrics
        val size = (24 * metrics.density + 0.5f).toInt()
        return icons.getOrPut(resourceId to metrics.densityDpi) { Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            density = metrics.densityDpi
            val drawable = checkNotNull(ContextCompat.getDrawable(context, resourceId)).mutate()
            drawable.setBounds(0, 0, size, size)
            drawable.draw(Canvas(this))
        } }
    }

    private fun actionIntent(timer: ActiveTimer, action: TimerNotificationAction): PendingIntent {
        val intent = Intent(context, TimerActionReceiver::class.java)
            .setData(Uri.Builder().scheme("pomodoro").authority("timer").appendPath(timer.id).appendPath(action.name).build())
            .putExtra("timer_id", timer.id).putExtra("timer_action", action.name)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    override fun completionVisible() = notifications.activeNotifications.any { it.id == 2 }

    override fun refreshCompletion(cycle: CompletedCycle?, preferences: Preferences) {
        if (cycle == null) {
            notifications.cancel(2)
            return
        }
        val existing = notifications.activeNotifications.firstOrNull { it.id == 2 } ?: return
        completion(cycle, preferences, silent = true, whenMs = existing.notification.`when`)
    }

    override fun finished(cycle: CompletedCycle, preferences: Preferences) = completion(cycle, preferences)

    private fun completion(cycle: CompletedCycle, preferences: Preferences, silent: Boolean = false, whenMs: Long = System.currentTimeMillis()) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val channelId = "timer_${preferences.soundEnabled}_${preferences.vibrationEnabled}_${preferences.soundUri.orEmpty().hashCode()}"
        val sound = preferences.soundUri?.let { uri ->
            runCatching { Uri.parse(uri).takeIf { RingtoneManager.getRingtone(context, it) != null } }.getOrNull()
        } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val channel = NotificationChannel(channelId, "Timer completion", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Focus and break completion alerts"
            enableVibration(preferences.vibrationEnabled)
            setSound(if (preferences.soundEnabled) sound else null,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        }
        notifications.createNotificationChannel(channel)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val title = if (cycle.mode == TimerMode.FOCUS) "Focus complete" else "Break complete"
        val next = cycle.mode.next()
        val start = if (next == TimerMode.FOCUS) "Start focus" else "Start break"
        val minutes = if (next == TimerMode.FOCUS) preferences.focusMinutes else preferences.breakMinutes
        val intent = Intent(context, TimerActionReceiver::class.java)
            .setAction(TimerActionReceiver.ACTION_START_NEXT)
            .setData(Uri.Builder().scheme("pomodoro").authority("cycle").appendPath(cycle.id).build())
            .putExtra("timer_id", cycle.id)
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val views = RemoteViews(context.packageName, R.layout.notification_timer).apply {
            setTextViewText(R.id.notification_mode, title)
            setViewVisibility(R.id.notification_countdown, View.GONE)
            setViewVisibility(R.id.notification_paused_time, View.VISIBLE)
            setTextViewText(R.id.notification_paused_time, "$start · $minutes min")
            setViewVisibility(R.id.notification_discard, View.GONE)
            setViewVisibility(R.id.notification_save, View.GONE)
            setImageViewBitmap(R.id.notification_pause_resume, controlIcon(R.drawable.ic_notification_resume))
            setContentDescription(R.id.notification_pause_resume, start)
            setOnClickPendingIntent(R.id.notification_pause_resume, pending)
        }
        notifications.notify(2, NotificationCompat.Builder(context, channelId)
            .setSmallIcon(io.github.kopytinia.pomodoro.R.drawable.ic_timer_notification)
            .setContentTitle(title)
            .setContentText("$start · $minutes min")
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views).setCustomBigContentView(views)
            .setWhen(whenMs).setOnlyAlertOnce(true).setSilent(silent)
            .setAllowSystemGeneratedContextualActions(false)
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_ALARM).build())
    }
}

class TimerActionReceiver : BroadcastReceiver() {
    companion object { const val ACTION_START_NEXT = "io.github.kopytinia.pomodoro.START_NEXT" }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("timer_id")?.takeIf { it.isNotBlank() } ?: return
        val startNext = intent.action == ACTION_START_NEXT
        val action = TimerNotificationAction.entries.find { it.name == intent.getStringExtra("timer_action") }
        if (!startNext && action == null) return
        val pending = goAsync()
        val app = context.applicationContext as PomodoroApplication
        app.scope.launch {
            try {
                app.repository.initialize()
                if (startNext) app.repository.startNextCycle(id)
                else app.repository.notificationAction(id, checkNotNull(action))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                app.repository.message.value = "Couldn't update the timer. Open Pomodoro and try again."
            } finally { pending.finish() }
        }
    }
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("timer_id") ?: return
        val pending = goAsync()
        (context.applicationContext as PomodoroApplication).scope.launch {
            try {
                val repo = (context.applicationContext as PomodoroApplication).repository
                repo.initialize()
                repo.completeIfDue(id)
            } finally { pending.finish() }
        }
    }
}

class RecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) return
        val pending = goAsync()
        val app = context.applicationContext as PomodoroApplication
        app.scope.launch {
            try {
                app.repository.initialize()
                app.repository.refreshAlarms()
            } finally { pending.finish() }
        }
    }
}
