package io.github.kopytinia.pomodoro

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kopytinia.pomodoro.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

val AppBackground = Color(0xFFF7F9F2)
val Ink = Color(0xFF20291F)
val Panel = Color.White
val Accent = Color(0xFF3D682D)
val Lavender = Color(0xFF71548D)
val Coral = Color(0xFFA34432)
val Muted = Color(0xFF60695B)
val Track = Color(0xFFDEE5D6)
val Palette = listOf(0xFFA9E66FL, 0xFFB6A1FFL, 0xFFFFAB91L, 0xFF7ED7E5L, 0xFFF3CF75L, 0xFFF49FBDL)

private val Colors = lightColorScheme(
    primary = Accent, onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBCF), onPrimaryContainer = Color(0xFF213D15),
    secondary = Accent, onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2ECD8), onSecondaryContainer = Color(0xFF2C4520),
    tertiary = Lavender, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEEE3F5), onTertiaryContainer = Color(0xFF3A244F),
    background = AppBackground, onBackground = Ink, surface = Panel, onSurface = Ink,
    surfaceVariant = Color(0xFFEEF1E7), onSurfaceVariant = Muted,
    outline = Color(0xFF79836F), outlineVariant = Color(0xFFD6DDCC),
    surfaceDim = Color(0xFFE3E8DC), surfaceBright = Color(0xFFFCFDF9),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF3F6EC),
    surfaceContainer = Color(0xFFEFF3E7), surfaceContainerHigh = Color(0xFFE9EFDF),
    surfaceContainerHighest = Color(0xFFE3EAD8),
    inverseSurface = Color(0xFF2E352B), inverseOnSurface = Color(0xFFF2F5EC),
    inversePrimary = Color(0xFFB0D996), error = Color(0xFFB3261E),
    onError = Color.White, errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        val model = ViewModelProvider(this)[MainViewModel::class.java]
        setContent { MaterialTheme(colorScheme = Colors) { PomodoroRoot(model) } }
    }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val repository = (application as PomodoroApplication).repository
    val snapshot = repository.snapshot
    val clock = MutableStateFlow(repository.clock())
    val pendingBackup = MutableStateFlow<Backup?>(null)
    val error = repository.message

    init {
        act {
            repository.initialize()
            while (currentCoroutineContext().isActive) {
                clock.value = repository.clock()
                repository.completeIfDue()
                delay(250)
            }
        }
    }

    fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) {
                if (e is CancellationException) throw e
                error.value = e.message ?: "Something went wrong. Your saved data has not been replaced."
            }
        }
    }

    fun refreshAlarms() = act {
        if (snapshot.value != null) {
            repository.completeIfDue()
            repository.alerts.schedule(snapshot.value?.timer, repository.clock())
        }
    }

    fun export(uri: Uri) = act {
        withContext(Dispatchers.IO) {
            val text = repository.exportBackup()
            checkNotNull(getApplication<Application>().contentResolver.openOutputStream(uri, "wt")) {
                "Couldn't open the selected backup location."
            }.bufferedWriter().use { it.write(text) }
        }
        error.value = "Backup saved. Keep a copy off your phone before a reset. Unfinished sessions are excluded."
    }

    fun previewRestore(uri: Uri) = act {
        pendingBackup.value = withContext(Dispatchers.IO) {
            val text = checkNotNull(getApplication<Application>().contentResolver.openInputStream(uri)) {
                "Couldn't open that backup."
            }.bufferedReader().use { it.readText() }
            History.parseBackup(text, System.currentTimeMillis())
        }
    }
}

@Composable
fun PomodoroRoot(model: MainViewModel) {
    val state by model.snapshot.collectAsStateWithLifecycle()
    val clock by model.clock.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val pendingBackup by model.pendingBackup.collectAsStateWithLifecycle()
    val pager = rememberPagerState(initialPage = 1, pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var permissionsRevision by remember { mutableIntStateOf(0) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionsRevision++ }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(model::export) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::previewRestore) }
    val sound = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val uri = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            state?.let { current -> model.act { model.repository.preferences(current.preferences.copy(soundUri = uri?.toString())) } }
        }
    }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) { permissionsRevision++; model.refreshAlarms() }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(error) {
        error?.let { snackbar.showSnackbar(it); if (model.error.value == it) model.error.value = null }
    }

    Scaffold(
        containerColor = AppBackground,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = AppBackground) {
                val labels = listOf("Statistics", "Timer", "Settings")
                val icons = listOf(Icons.Outlined.BarChart, Icons.Outlined.Timer, Icons.Outlined.Tune)
                labels.forEachIndexed { index, label ->
                    NavigationBarItem(selected = pager.currentPage == index,
                        onClick = { scope.launch { pager.animateScrollToPage(index) } },
                        icon = { Icon(icons[index], contentDescription = null) }, label = { Text(label) })
                }
            }
        },
    ) { padding ->
        val current = state
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = androidx.compose.ui.Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            HorizontalPager(pager, Modifier.fillMaxSize().padding(padding)) { page ->
                when (page) {
                    0 -> StatisticsScreen(current, model)
                    1 -> TimerScreen(current, clock, model)
                    2 -> SettingsScreen(current, model,
                        notificationAllowed = permissionsRevision.let {
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                        },
                        exactAllowed = permissionsRevision.let { model.repository.alerts.preciseAllowed() },
                        requestNotifications = { notifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        requestExact = {
                            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                        },
                        openNotificationSettings = { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) },
                        pickSound = {
                            sound.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current.preferences.soundUri?.let(Uri::parse)))
                        },
                        export = { export.launch("pomodoro-backup-${java.time.LocalDate.now()}.json") },
                        restore = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    )
                }
            }
        }
    }
    pendingBackup?.let { backup ->
        AlertDialog(onDismissRequest = { model.pendingBackup.value = null },
            title = { Text("Replace data from backup?") },
            text = { Text("Restore ${backup.events.size} focus events, ${backup.tags.size} tags, and settings. This replaces current history and cancels any running or paused timer. Export your current data first if you want to keep it.") },
            confirmButton = { TextButton(onClick = {
                model.act { model.repository.restore(backup); model.pendingBackup.value = null; model.error.value = "Backup restored." }
            }) { Text("Replace and restore") } },
            dismissButton = { TextButton(onClick = { model.pendingBackup.value = null }) { Text("Cancel") } })
    }
}
