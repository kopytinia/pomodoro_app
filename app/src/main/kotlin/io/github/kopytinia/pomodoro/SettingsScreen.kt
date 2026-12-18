package io.github.kopytinia.pomodoro

import android.media.RingtoneManager
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.kopytinia.pomodoro.core.*

@Composable
fun SettingsScreen(
    state: AppSnapshot, model: MainViewModel, notificationAllowed: Boolean, exactAllowed: Boolean,
    requestNotifications: () -> Unit, requestExact: () -> Unit, openNotificationSettings: () -> Unit,
    pickSound: () -> Unit, export: () -> Unit, restore: () -> Unit,
) {
    var durations by remember { mutableStateOf(false) }
    var addingTag by remember { mutableStateOf(false) }
    var editingTag by remember { mutableStateOf<FocusTag?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val soundName = remember(state.preferences.soundUri) {
        state.preferences.soundUri?.let { uri ->
            runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }.getOrNull()
        } ?: "System default"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PageTitle("Make it yours", "Settings.", "A rhythm that works for you.")
        SectionCard("Timer") {
            Text("Focus: ${state.preferences.focusMinutes} min · Break: ${state.preferences.breakMinutes} min", color = Muted)
            OutlinedButton(onClick = { durations = true }) { Icon(Icons.Outlined.Schedule, null); Spacer(Modifier.width(8.dp)); Text("Change durations") }
            Text("Changes apply to your next session. Every session starts manually.", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        SectionCard("Alerts") {
            SwitchRow("Sound", "At the end of focus and breaks", state.preferences.soundEnabled) { value ->
                model.act { model.repository.preferences(state.preferences.copy(soundEnabled = value)) }
            }
            SwitchRow("Vibration", "Use your phone's vibration", state.preferences.vibrationEnabled) { value ->
                model.act { model.repository.preferences(state.preferences.copy(vibrationEnabled = value)) }
            }
            OutlinedButton(onClick = pickSound, enabled = state.preferences.soundEnabled) { Icon(Icons.Outlined.MusicNote, null); Spacer(Modifier.width(8.dp)); Text(soundName, maxLines = 1) }
            if (!notificationAllowed) {
                Text("Notifications are off. Enable them to receive completion sounds and vibration.", color = Coral)
                FilledTonalButton(onClick = requestNotifications) { Text("Enable notifications") }
            }
            if (!exactAllowed) {
                Text("Allow precise alarms for on-time alerts when your screen is locked. Without this, Android can delay the alert.", color = Coral)
                FilledTonalButton(onClick = requestExact) { Text("Allow precise alarms") }
            }
            TextButton(onClick = openNotificationSettings) { Text("Android notification settings") }
            Text("Phone sound settings, notification channels, and Do Not Disturb can affect alerts.", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        SectionCard("Focus tags") {
            state.tags.filter { showArchived || !it.archived }.forEach { tag ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(Color(tag.color), CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Text(tag.name + if (tag.archived) " (archived)" else "", Modifier.weight(1f))
                    IconButton(onClick = { editingTag = tag }) { Icon(Icons.Outlined.Edit, "Edit ${tag.name}") }
                    IconButton(onClick = { model.act { model.repository.saveTag(tag.copy(archived = !tag.archived)) } }) {
                        Icon(if (tag.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                            if (tag.archived) "Restore ${tag.name}" else "Archive ${tag.name}")
                    }
                }
            }
            OutlinedButton(onClick = { addingTag = true }) { Icon(Icons.Outlined.Add, null); Text("Add tag") }
            if (state.tags.any { it.archived }) TextButton(onClick = { showArchived = !showArchived }) {
                Text(if (showArchived) "Hide archived tags" else "Show archived tags")
            }
        }
        SectionCard("Progress theme") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Palette.take(4).forEachIndexed { index, value -> Box(Modifier.width(16.dp).height((16 + index * 8).dp).background(Color(value), CircleShape)) }
                Spacer(Modifier.width(8.dp)); Text("Rectangles", color = Accent)
            }
            Text("The first theme. Forests and jars can share the same history later.", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        SectionCard("Your data") {
            Text("History and settings stay on this phone. Save a backup to your laptop or cloud storage before resetting or replacing it.", color = Muted)
            OutlinedButton(onClick = export, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.FileUpload, null); Spacer(Modifier.width(8.dp)); Text("Export backup") }
            OutlinedButton(onClick = restore, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.FileDownload, null); Spacer(Modifier.width(8.dp)); Text("Restore backup") }
            Text("Plain JSON · history, tags, settings · unfinished sessions excluded", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Text("Pomodoro 0.1.0 · Open source · MIT license", style = MaterialTheme.typography.bodySmall, color = Muted)
    }
    if (durations) DurationDialog(state.preferences, onClose = { durations = false }) { preferences ->
        model.act { model.repository.preferences(preferences); durations = false }
    }
    if (addingTag || editingTag != null) TagDialog(state.tags, editingTag, onClose = { addingTag = false; editingTag = null }) { tag ->
        model.act { model.repository.saveTag(tag); addingTag = false; editingTag = null }
    }
}

@Composable
private fun SwitchRow(title: String, description: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title); Text(description, style = MaterialTheme.typography.bodySmall, color = Muted) }
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun DurationDialog(preferences: Preferences, onClose: () -> Unit, onSave: (Preferences) -> Unit) {
    var focus by remember { mutableStateOf(preferences.focusMinutes.toString()) }
    var rest by remember { mutableStateOf(preferences.breakMinutes.toString()) }
    val valid = focus.toIntOrNull() in 1..1440 && rest.toIntOrNull() in 1..1440
    AlertDialog(onDismissRequest = onClose, title = { Text("Session durations") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(focus, { focus = it }, label = { Text("Focus minutes") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(rest, { rest = it }, label = { Text("Break minutes") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Text("Choose 1–1,440 minutes. The current timer keeps its duration.", color = Muted)
        }
    }, confirmButton = { TextButton(enabled = valid, onClick = { onSave(preferences.copy(focusMinutes = focus.toInt(), breakMinutes = rest.toInt())) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}

@Composable
private fun TagDialog(tags: List<FocusTag>, existing: FocusTag?, onClose: () -> Unit, onSave: (FocusTag) -> Unit) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var color by remember { mutableLongStateOf(existing?.color ?: Palette[tags.size % Palette.size]) }
    val valid = name.trim().isNotEmpty() && name.trim().length <= 60 && tags.none { it.id != existing?.id && it.name.equals(name.trim(), ignoreCase = true) }
    AlertDialog(onDismissRequest = onClose, title = { Text(if (existing == null) "New focus tag" else "Edit tag") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Tag name") }, singleLine = true,
                supportingText = { Text("A unique name, up to 60 characters") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Palette.forEachIndexed { index, value ->
                    IconButton(onClick = { color = value }, modifier = Modifier.size(36.dp).background(Color(value), CircleShape)) {
                        if (color == value) Icon(Icons.Outlined.Check, "Selected color ${index + 1}", tint = Ink)
                        else Icon(Icons.Outlined.Circle, "Color ${index + 1}", tint = Color.Transparent)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(enabled = valid, onClick = { onSave(FocusTag(existing?.id ?: newId(), name.trim(), color, existing?.archived ?: false)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}
