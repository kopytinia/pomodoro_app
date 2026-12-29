package io.github.kopytinia.pomodoro

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/** Keeps a user-started countdown out of the cached-app freezer; alarms also wake at its deadline. */
class TimerForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var runner: Job? = null
    private val repository get() = (application as PomodoroApplication).repository

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val alerts = repository.alerts as TimerAlerts
        startForeground(1, alerts.foregroundNotification(repository.snapshot.value?.timer, repository.clock()),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        runner?.cancel()
        runner = scope.launch {
            try {
                repository.initialize()
                repository.completeIfDue()
                val power = getSystemService(PowerManager::class.java)
                repository.snapshot.filterNotNull().collectLatest { state ->
                    val timer = state.timer
                    if (timer == null || timer.paused) {
                        // Detach first: Android won't let an ordinary cancel remove a foreground notification.
                        // Re-read under the repository lock before clearing/reposting it for the idle/paused state.
                        stopForeground(STOP_FOREGROUND_DETACH)
                        repository.refreshNotification()
                        stopSelfResult(startId)
                        return@collectLatest
                    }
                    while (currentCoroutineContext().isActive) {
                        repository.completeIfDue(timer.id)
                        val current = repository.snapshot.value?.timer
                        if (current?.id != timer.id || current.paused) return@collectLatest
                        if (power.isInteractive) repository.refreshNotification()
                        delay(minOf(1_000L, current.remaining(repository.clock()).coerceAtLeast(1L)))
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("Pomodoro", "Background timer failed; saved state and completion alarm retained", e)
                repository.message.value = "Couldn't refresh the background timer. Open Pomodoro to recover it."
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelfResult(startId)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        stopForeground(STOP_FOREGROUND_DETACH)
        super.onDestroy()
    }
}
