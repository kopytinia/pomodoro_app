package io.github.kopytinia.pomodoro

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kopytinia.pomodoro.core.*
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun PageTitle(eyebrow: String, title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(eyebrow.uppercase(), style = MaterialTheme.typography.labelMedium, color = Lime, letterSpacing = 2.sp)
        Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}

@Composable
fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
fun TagPicker(tags: List<FocusTag>, selected: String?, enabled: Boolean = true, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTag = tags.find { it.id == selected }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.AutoMirrored.Outlined.Label, null, tint = selectedTag?.let { Color(it.color) } ?: Muted)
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
fun TimerScreen(state: AppSnapshot, clock: ClockReading, model: MainViewModel) {
    var nextModeName by rememberSaveable { mutableStateOf(TimerMode.FOCUS.name) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val timer = state.timer
    val context = LocalContext.current
    val notificationsEnabled = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val nextMode = TimerMode.valueOf(nextModeName)
    val mode = timer?.mode ?: nextMode
    LaunchedEffect(timer?.id) {
        timer?.let { nextModeName = if (it.mode == TimerMode.FOCUS) TimerMode.BREAK.name else TimerMode.FOCUS.name }
    }
    val total = timer?.plannedMs ?: (if (mode == TimerMode.FOCUS) state.preferences.focusMinutes else state.preferences.breakMinutes) * 60_000L
    val remaining = timer?.remaining(clock) ?: total
    val seconds = (remaining + 999) / 1000
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val todayTotal = remember(state.events, today) {
        History.dailyTotals(state.events, today, today.plusDays(1), zone).getValue(today).values.sum()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Box(Modifier.fillMaxWidth()) {
            PageTitle("Your own pace", if (mode == TimerMode.FOCUS) "Time to focus." else "Take a breath.",
                "One session at a time. Start when you're ready.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TimerMode.entries.forEach { option ->
                FilterChip(selected = mode == option, enabled = timer == null,
                    onClick = { nextModeName = option.name }, label = { Text(if (option == TimerMode.FOCUS) "Focus" else "Break") })
            }
        }
        if (!notificationsEnabled || !model.repository.alerts.preciseAllowed()) {
            Text("For reliable completion alerts, enable notifications and precise alarms in Settings.",
                style = MaterialTheme.typography.bodySmall, color = Coral)
        }
        Box(Modifier.size(266.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                drawArc(Color(0xFF2C3447), -90f, 360f, false, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
                val progress = if (timer == null) 1f else (remaining.toFloat() / total).coerceIn(0f, 1f)
                drawArc(if (mode == TimerMode.FOCUS) Lime else Lavender, -90f, 360f * progress,
                    false, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (timer?.paused == true) "PAUSED" else if (timer != null) "IN PROGRESS" else "READY",
                    color = Muted, style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp)
                Text("%02d:%02d".format(seconds / 60, seconds % 60), fontSize = 56.sp, fontWeight = FontWeight.Light)
                Text(timer?.tagId?.let { id -> state.tags.find { it.id == id }?.name }
                    ?: if (mode == TimerMode.FOCUS) "Make this time yours" else "Rest is part of the work", color = Muted)
            }
        }
        if (timer == null) {
            if (mode == TimerMode.FOCUS) {
                TagPicker(state.tags, selectedTag) { selectedTag = it }
            }
            Button(onClick = { model.act { model.repository.start(mode, selectedTag?.takeIf { id -> state.tags.any { it.id == id && !it.archived } }) } },
                modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Outlined.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (mode == TimerMode.FOCUS) "Start focus" else "Start break", style = MaterialTheme.typography.titleMedium)
            }
        } else {
            if (timer.mode == TimerMode.FOCUS) {
                Button(onClick = { model.act { if (timer.paused) model.repository.resume() else model.repository.pause() } },
                    modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(if (timer.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, null)
                    Spacer(Modifier.width(8.dp)); Text(if (timer.paused) "Resume" else "Pause")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { model.act { model.repository.endAndSave() } }, modifier = Modifier.weight(1f)) { Text("End & save") }
                    TextButton(onClick = { confirmDiscard = true }, modifier = Modifier.weight(1f)) { Text("Discard", color = Coral) }
                }
            } else {
                OutlinedButton(onClick = { model.act { model.repository.discard() } }, modifier = Modifier.fillMaxWidth()) { Text("End break") }
            }
        }
        SectionCard("Today's recorded focus") {
            Text(formatDuration(todayTotal), style = MaterialTheme.typography.headlineMedium, color = Lime)
            Text("Every bit of saved focus adds to your progress.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text("Swipe right for progress · left for settings", style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
    }
    if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false }, title = { Text("Discard this session?") },
        text = { Text("Its focus time will not be added to your history.") },
        confirmButton = { TextButton(onClick = { model.act { model.repository.discard() }; confirmDiscard = false }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep session") } })
}
