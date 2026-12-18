package io.github.kopytinia.pomodoro

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.kopytinia.pomodoro.core.*
import kotlinx.coroutines.*

interface AlertController {
    fun preciseAllowed(): Boolean
    fun schedule(timer: ActiveTimer?, clock: ClockReading)
    fun finished(mode: TimerMode, preferences: Preferences)
}

class TimerAlerts(private val context: Context) : AlertController {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    override fun preciseAllowed(): Boolean = alarms.canScheduleExactAlarms()
    private fun alarmIntent(id: String = "") = PendingIntent.getBroadcast(context, 1,
        Intent(context, TimerReceiver::class.java).putExtra("timer_id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    override fun schedule(timer: ActiveTimer?, clock: ClockReading) {
        alarms.cancel(alarmIntent())
        if (timer == null || timer.paused) return
        val trigger = clock.elapsedMs + timer.remaining(clock)
        val pending = alarmIntent(timer.id)
        try {
            if (preciseAllowed()) alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
        } catch (_: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
        }
    }

    override fun finished(mode: TimerMode, preferences: Preferences) {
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
        val title = if (mode == TimerMode.FOCUS) "Focus complete" else "Break complete"
        notifications.notify(2, NotificationCompat.Builder(context, channelId)
            .setSmallIcon(io.github.kopytinia.pomodoro.R.drawable.ic_timer_notification)
            .setContentTitle(title).setContentText("Your next session starts when you're ready.")
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_ALARM).build())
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
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) return
        val pending = goAsync()
        val app = context.applicationContext as PomodoroApplication
        app.scope.launch {
            try {
                app.repository.initialize()
                app.repository.completeIfDue()
                app.repository.alerts.schedule(app.repository.snapshot.value?.timer, app.repository.clock())
            } finally { pending.finish() }
        }
    }
}
