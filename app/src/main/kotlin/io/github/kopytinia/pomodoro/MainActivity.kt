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

val AppBackground = Color.White
val Ink = Color.Black
val Panel = Color.White
val Accent = Color(0xFF3D682D)
val BreakAccent = Color(0xFFC63D3D)
val Muted = Color(0xFF555555)
val Track = Color(0xFFE6E6E6)
val Palette = listOf(0xFFA9E66FL, 0xFFB6A1FFL, 0xFFFFAB91L, 0xFF7ED7E5L, 0xFFF3CF75L, 0xFFF49FBDL)

private val Colors = lightColorScheme(
    primary = Accent, onPrimary = Color.White,
    primaryContainer = Color(0xFFF1F1F1), onPrimaryContainer = Ink,
    secondary = Ink, onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1F1F1), onSecondaryContainer = Ink,
    tertiary = Ink, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF1F1F1), onTertiaryContainer = Ink,
    background = AppBackground, onBackground = Ink, surface = Panel, onSurface = Ink,
    surfaceVariant = Color(0xFFF5F5F5), onSurfaceVariant = Muted,
    outline = Color(0xFF777777), outlineVariant = Track,
    surfaceDim = Color(0xFFF1F1F1), surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFF5F5F5),
    inverseSurface = Ink, inverseOnSurface = Color.White,
    inversePrimary = Color.White, error = Ink,
    onError = Color.White, errorContainer = Color(0xFFF5F5F5), onErrorContainer = Ink,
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
        error.value = "Backup saved."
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
                    1 -> TimerScreen(current, clock, model,
                        openSettings = { scope.launch { pager.animateScrollToPage(2) } },
                        ringInteractive = pager.currentPage == 1 && !pager.isScrollInProgress)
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
            text = { Text("Replace current history and settings with ${backup.events.size} sessions and ${backup.tags.size} tags. This stops the current timer.") },
            confirmButton = { TextButton(onClick = {
                model.act { model.repository.restore(backup); model.pendingBackup.value = null; model.error.value = "Backup restored." }
            }) { Text("Replace and restore") } },
            dismissButton = { TextButton(onClick = { model.pendingBackup.value = null }) { Text("Cancel") } })
    }
}
