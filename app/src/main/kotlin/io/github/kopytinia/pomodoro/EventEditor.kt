package io.github.kopytinia.pomodoro

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.kopytinia.pomodoro.core.*
import java.time.*
import java.time.format.DateTimeFormatter

@Composable
fun EventEditor(state: AppSnapshot, existing: FocusEvent?, selectedDay: LocalDate, model: MainViewModel, onClose: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val initialEnd = if (selectedDay == LocalDate.now()) System.currentTimeMillis()
        else selectedDay.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
    var start by remember { mutableLongStateOf(existing?.startMs ?: initialEnd - state.preferences.focusMinutes * 60_000L) }
    var end by remember { mutableLongStateOf(existing?.endMs ?: initialEnd) }
    var tag by remember { mutableStateOf(existing?.tagId) }
    val intervals = remember { mutableStateListOf<FocusInterval>().apply {
        addAll(existing?.intervals ?: listOf(FocusInterval(start, end)))
    } }
    var expanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    val event = FocusEvent(existing?.id ?: "preview", start, end, tag, intervals.toList(), existing?.source ?: "manual")
    val validation = runCatching {
        History.validate(state.tags, state.events.filterNot { it.id == existing?.id } + event, state.preferences, System.currentTimeMillis())
    }.exceptionOrNull()?.message
    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = Panel, modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (existing == null) "Add focus event" else "Edit focus event", style = MaterialTheme.typography.headlineSmall)
                DateTimeControl("Start", start) { value ->
                    start = value
                    intervals[0] = intervals[0].copy(startMs = value)
                }
                DateTimeControl("End", end) { value ->
                    end = value
                    intervals[intervals.lastIndex] = intervals.last().copy(endMs = value)
                }
                TagPicker(state.tags, tag) { tag = it }
                Text("Active focus: ${formatDuration(event.durationMs)}", color = Accent, style = MaterialTheme.typography.titleMedium)
                Text("Times use ${zone.id}. Paused time is excluded.", color = Muted, style = MaterialTheme.typography.bodySmall)
                if (intervals.size > 1) {
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide active intervals" else "Edit active intervals (${intervals.size})") }
                    if (expanded) intervals.forEachIndexed { index, interval ->
                        HorizontalDivider()
                        Text("Focus interval ${index + 1}", style = MaterialTheme.typography.labelLarge)
                        DateTimeControl("From", interval.startMs) { value ->
                            intervals[index] = interval.copy(startMs = value)
                            if (index == 0) start = value
                        }
                        DateTimeControl("Until", interval.endMs) { value ->
                            intervals[index] = interval.copy(endMs = value)
                            if (index == intervals.lastIndex) end = value
                        }
                    }
                }
                (localError ?: validation)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text("Cancel") }
                    Button(enabled = validation == null, onClick = {
                        model.act {
                            try { model.repository.saveEvent(event.copy(id = existing?.id ?: newId())); onClose() }
                            catch (e: IllegalArgumentException) { localError = e.message }
                        }
                    }) { Text("Save") }
                }
                if (existing != null) TextButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.DeleteOutline, null, tint = Coral); Spacer(Modifier.width(6.dp)); Text("Delete event", color = Coral)
                }
            }
        }
    }
    if (confirmDelete && existing != null) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this event?") }, text = { Text("Its focus time will also be removed from your statistics.") },
        confirmButton = { TextButton(onClick = { model.act { model.repository.deleteEvent(existing.id); onClose() } }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
}

@Composable
private fun DateTimeControl(label: String, milliseconds: Long, onChange: (Long) -> Unit) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val value = Instant.ofEpochMilli(milliseconds).atZone(zone)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
        OutlinedButton(onClick = {
            DatePickerDialog(context, { _, year, month, day ->
                TimePickerDialog(context, { _, hour, minute ->
                    onChange(LocalDateTime.of(year, month + 1, day, hour, minute).atZone(zone).toInstant().toEpochMilli())
                }, value.hour, value.minute, true).show()
            }, value.year, value.monthValue - 1, value.dayOfMonth).show()
        }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.CalendarToday, null); Spacer(Modifier.width(8.dp))
            Text(value.format(DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm")))
        }
    }
}
