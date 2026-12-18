package io.github.kopytinia.pomodoro

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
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
import androidx.compose.ui.platform.LocalContext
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
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)) {
            Icon(Icons.AutoMirrored.Outlined.Label, null)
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
    var nextModeName by rememberSaveable { mutableStateOf(TimerMode.FOCUS.name) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val timer = state.timer
    val context = LocalContext.current
    val notificationsEnabled = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val nextMode = TimerMode.valueOf(nextModeName)
    val mode = timer?.mode ?: nextMode
    var oneTimeMinutes by rememberSaveable(mode) { mutableStateOf<Int?>(null) }
    val defaultMinutes = if (mode == TimerMode.FOCUS) state.preferences.focusMinutes else state.preferences.breakMinutes
    LaunchedEffect(timer?.id) {
        timer?.let { nextModeName = if (it.mode == TimerMode.FOCUS) TimerMode.BREAK.name else TimerMode.FOCUS.name }
    }
    val selectedMinutes = oneTimeMinutes ?: defaultMinutes
    val total = timer?.plannedMs ?: selectedMinutes * 60_000L
    val remaining = timer?.remaining(clock) ?: total
    val seconds = (remaining + 999) / 1000
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val todayTotal = remember(state.events, today) {
        History.dailyTotals(state.events, today, today.plusDays(1), zone).getValue(today).values.sum()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TimerMode.entries.forEach { option ->
                FilterChip(selected = mode == option, enabled = timer == null,
                    onClick = { nextModeName = option.name }, label = { Text(if (option == TimerMode.FOCUS) "Focus" else "Break") })
            }
        }
        if (!notificationsEnabled || !model.repository.alerts.preciseAllowed()) {
            TextButton(onClick = openSettings, colors = ButtonDefaults.textButtonColors(contentColor = Ink)) {
                Icon(Icons.Outlined.NotificationsOff, null)
                Spacer(Modifier.width(8.dp))
                Text(if (!notificationsEnabled) "Notifications off" else "Precise alarms off")
            }
        }
        Spacer(Modifier.height(8.dp))
        TimerRing(
            enabled = timer == null,
            interactive = ringInteractive,
            minutes = selectedMinutes,
            mode = mode,
            remainingFraction = (remaining.toFloat() / total).coerceIn(0f, 1f),
            onMinutesChanged = { oneTimeMinutes = it.takeUnless { value -> value == defaultMinutes } },
            modifier = Modifier.size(266.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (timer?.paused == true) Text("Paused", style = MaterialTheme.typography.labelLarge)
                if (timer == null && oneTimeMinutes != null) Text("Next only", style = MaterialTheme.typography.labelMedium)
                if (timer == null && oneTimeMinutes == null &&
                    (defaultMinutes !in DurationDial.MIN_MINUTES..DurationDial.MAX_MINUTES || defaultMinutes % DurationDial.STEP_MINUTES != 0)) {
                    Text("Saved default", style = MaterialTheme.typography.labelMedium)
                }
                Text("%02d:%02d".format(seconds / 60, seconds % 60), fontSize = 56.sp, fontWeight = FontWeight.Normal)
                timer?.tagId?.let { id -> state.tags.find { it.id == id }?.let { Text(it.name) } }
                if (timer == null && oneTimeMinutes != null) {
                    IconButton(onClick = { oneTimeMinutes = null }) {
                        Icon(Icons.Outlined.Restore, "Use saved duration: $defaultMinutes minutes", Modifier.size(20.dp))
                    }
                }
            }
        }
        if (timer == null) {
            if (mode == TimerMode.FOCUS) TagPicker(state.tags, selectedTag) { selectedTag = it }
            Button(onClick = { model.act {
                model.repository.start(mode, selectedTag?.takeIf { id -> state.tags.any { it.id == id && !it.archived } }, oneTimeMinutes)
                oneTimeMinutes = null
            } },
                modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Outlined.PlayArrow, null)
                Spacer(Modifier.width(8.dp)); Text("Start")
            }
        } else if (timer.mode == TimerMode.FOCUS) {
            Button(onClick = { model.act { if (timer.paused) model.repository.resume() else model.repository.pause() } },
                modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(if (timer.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, null)
                Spacer(Modifier.width(8.dp)); Text(if (timer.paused) "Resume" else "Pause")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { model.act { model.repository.endAndSave() } }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)) { Text("End & save") }
                TextButton(onClick = { confirmDiscard = true }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(contentColor = Ink)) { Text("Discard") }
            }
        } else {
            OutlinedButton(onClick = { model.act { model.repository.discard() } }, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink)) { Text("End break") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Today")
            Text(formatDuration(todayTotal), fontWeight = FontWeight.Medium)
        }
    }
    if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false }, title = { Text("Discard session?") },
        confirmButton = { TextButton(onClick = { model.act { model.repository.discard() }; confirmDiscard = false }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancel") } })
}
