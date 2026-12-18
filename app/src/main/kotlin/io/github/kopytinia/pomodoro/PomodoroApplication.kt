package io.github.kopytinia.pomodoro

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.*

class PomodoroApplication : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val repository by lazy {
        PomodoroRepository(this, Room.databaseBuilder(this, PomodoroDatabase::class.java, "pomodoro.db").build())
    }
}
