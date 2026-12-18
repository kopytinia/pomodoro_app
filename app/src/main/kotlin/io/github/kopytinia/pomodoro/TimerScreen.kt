package io.github.kopytinia.pomodoro

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kopytinia.pomodoro.core.*
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun PageTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Ink)
}

@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    OutlinedCard(colors = CardDefaults.outlinedCardColors(containerColor = Panel),
        border = BorderStroke(1.dp, Track), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            content()
        }
    }
}

@Composable
fun TagPicker(tags: List<FocusTag>, selected: String?, enabled: Boolean = true, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTag = tags.find { it.id == selected }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)) {
            Icon(Icons.AutoMirrored.Outlined.Label, null, tint = selectedTag?.let { Color(it.color) } ?: Ink)
            Spacer(Modifier.width(8.dp))
            Text(selectedTag?.name ?: "No tag")
            Spacer(Modifier.weight(1f))
            Icon(Icons.Outlined.ExpandMore, null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("No tag") }, onClick = { onSelect(null); expanded = false })
            tags.filter { !it.archived || it.id == selected }.forEach { tag ->
                DropdownMenuItem(text = { Text(tag.name) },
                    leadingIcon = { Icon(Icons.Outlined.Circle, null, tint = Color(tag.color)) },
                    onClick = { onSelect(tag.id); expanded = false })
            }
        }
    }
}

@Composable
fun TimerScreen(state: AppSnapshot, clock: ClockReading, model: MainViewModel, openSettings: () -> Unit, ringInteractive: Boolean) {
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val timer = state.timer
    val context = LocalContext.current
    val notificationsEnabled = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val mode = timer?.mode ?: state.nextMode
    val pendingTag = selectedTag?.takeIf { id -> state.tags.any { it.id == id && !it.archived } }
    val focusTag = state.tags.find { it.id == if (timer == null) pendingTag else timer.tagId }
    val timerColor = (if (mode == TimerMode.BREAK) BreakAccent else focusTag?.let { Color(it.color) } ?: Accent).compositeOver(AppBackground)
    val timerTextColor = remember(timerColor) { readableTimerColor(timerColor) }
    val range = DurationDial.range(mode)
    var oneTimeMinutes by rememberSaveable(mode) { mutableStateOf<Int?>(null) }
    val defaultMinutes = if (mode == TimerMode.FOCUS) state.preferences.focusMinutes else state.preferences.breakMinutes
    val selectedMinutes = oneTimeMinutes ?: defaultMinutes
    val total = timer?.plannedMs ?: selectedMinutes * 60_000L
    val remaining = timer?.remaining(clock) ?: total
    val seconds = (remaining + 999) / 1000
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val todayTotal = remember(state.events, today) {
        History.dailyTotals(state.events, today, today.plusDays(1), zone).getValue(today).values.sum()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight
        val ringSize = (maxWidth - 40.dp).coerceAtMost(340.dp)
        val actionsHeight = if (timer == null) 112.dp else 88.dp
        val contentHeight = (viewportHeight - actionsHeight - 56.dp).coerceAtLeast(0.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewportHeight)
            .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.fillMaxWidth().heightIn(min = contentHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Today")
                    Text("${todayTotal / 60_000L} min", fontWeight = FontWeight.Medium)
                }
                if (!notificationsEnabled || !model.repository.alerts.preciseAllowed()) {
                    TextButton(onClick = openSettings, colors = ButtonDefaults.textButtonColors(contentColor = Ink)) {
                        Icon(Icons.Outlined.NotificationsOff, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (!notificationsEnabled) "Notifications off" else "Precise alarms off")
                    }
                }
                TimerRing(
                    enabled = timer == null,
                    interactive = ringInteractive,
                    minutes = selectedMinutes,
                    mode = mode,
                    color = timerColor,
                    remainingFraction = (remaining.toFloat() / total).coerceIn(0f, 1f),
                    onMinutesChanged = { oneTimeMinutes = it.takeUnless { value -> value == defaultMinutes } },
                    modifier = Modifier.size(ringSize),
                ) {
                    val clockSize = if (ringSize >= 300.dp) 64.sp else 56.sp
                    Text("%02d:%02d".format(seconds / 60, seconds % 60), Modifier.align(Alignment.Center),
                        fontSize = clockSize, lineHeight = clockSize, fontWeight = FontWeight.Normal, color = timerTextColor,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)))
                    Column(Modifier.align(Alignment.Center).offset(y = (-66).dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (mode == TimerMode.FOCUS) "Focus" else "Break", style = MaterialTheme.typography.labelLarge, color = timerTextColor)
                        if (timer?.paused == true) Text("Paused", style = MaterialTheme.typography.labelMedium)
                        if (timer == null && oneTimeMinutes != null) Text("Next only", style = MaterialTheme.typography.labelMedium)
                        if (timer == null && oneTimeMinutes == null && !range.contains(defaultMinutes)) {
                            Text("Saved default", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Column(Modifier.align(Alignment.Center).offset(y = 64.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        timer?.tagId?.let { id -> state.tags.find { it.id == id }?.let { Text(it.name) } }
                        if (timer == null && oneTimeMinutes != null) {
                            IconButton(onClick = { oneTimeMinutes = null }) {
                                Icon(Icons.Outlined.Restore, "Use saved duration: $defaultMinutes minutes", Modifier.size(20.dp))
                            }
                        }
                    }
                }
                if (timer == null && mode == TimerMode.FOCUS) TagPicker(state.tags, pendingTag) { selectedTag = it }
                else Spacer(Modifier.height(48.dp))
            }
            TimerActions(
                timer = timer,
                mode = mode,
                color = timerColor,
                onStart = { model.act {
                    model.repository.start(mode, pendingTag, oneTimeMinutes)
                    oneTimeMinutes = null
                } },
                onSkip = { model.act { model.repository.skip() } },
                onPauseResume = { model.act { if (timer?.paused == true) model.repository.resume() else model.repository.pause() } },
                onDiscard = { confirmDiscard = true },
                onSaveContinue = { model.act { model.repository.endAndSave() } },
            )
        }
    }
    if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false }, title = { Text("Discard session?") },
        confirmButton = { TextButton(onClick = { model.act { model.repository.discard() }; confirmDiscard = false }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancel") } })
}

@Composable
private fun TimerActions(
    timer: ActiveTimer?, mode: TimerMode, color: Color,
    onStart: () -> Unit, onSkip: () -> Unit, onPauseResume: () -> Unit,
    onDiscard: () -> Unit, onSaveContinue: () -> Unit,
) {
    val modeName = if (mode == TimerMode.FOCUS) "focus" else "break"
    val nextName = if (mode.next() == TimerMode.FOCUS) "focus" else "break"
    val foreground = if (ColorUtils.calculateContrast(Ink.toArgb(), color.toArgb()) >=
        ColorUtils.calculateContrast(Color.White.toArgb(), color.toArgb())) Ink else Color.White
    val primaryColors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = foreground)
    if (timer == null) {
        Box(Modifier.fillMaxWidth().height(112.dp), contentAlignment = Alignment.Center) {
            FilledIconButton(onClick = onStart, modifier = Modifier.size(112.dp), colors = primaryColors) {
                Icon(Icons.Outlined.PlayArrow, "Start $modeName", Modifier.size(56.dp))
            }
            OutlinedIconButton(onClick = onSkip, modifier = Modifier.align(Alignment.CenterEnd).size(64.dp)) {
                Icon(Icons.Outlined.SkipNext, "Skip to $nextName", Modifier.size(32.dp))
            }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            OutlinedIconButton(onClick = onDiscard, modifier = Modifier.size(80.dp)) {
                Icon(Icons.Outlined.Close, "Discard session", Modifier.size(36.dp))
            }
            FilledIconButton(onClick = onPauseResume, modifier = Modifier.size(88.dp), colors = primaryColors) {
                Icon(if (timer.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    if (timer.paused) "Resume" else "Pause", Modifier.size(40.dp))
            }
            OutlinedIconButton(onClick = onSaveContinue, modifier = Modifier.size(80.dp)) {
                Icon(Icons.Outlined.Done, "Save and continue to $nextName", Modifier.size(36.dp))
            }
        }
    }
}

private fun readableTimerColor(accent: Color): Color {
    val original = accent.toArgb()
    for (step in 0..20) {
        val candidate = ColorUtils.blendARGB(original, Ink.toArgb(), step / 20f)
        if (ColorUtils.calculateContrast(candidate, AppBackground.toArgb()) >= 4.5) return Color(candidate)
    }
    return Ink
}
