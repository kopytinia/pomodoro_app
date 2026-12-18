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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kopytinia.pomodoro.core.*

@Composable
fun SettingsScreen(
    state: AppSnapshot, model: MainViewModel, notificationAllowed: Boolean, exactAllowed: Boolean,
    requestNotifications: () -> Unit, requestExact: () -> Unit, openNotificationSettings: () -> Unit,
    pickSound: () -> Unit, export: () -> Unit, restore: () -> Unit,
) {
    var expandedGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var editingDuration by remember { mutableStateOf<TimerMode?>(null) }
    var addingTag by remember { mutableStateOf(false) }
    var editingTag by remember { mutableStateOf<FocusTag?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val soundName = remember(state.preferences.soundUri) {
        state.preferences.soundUri?.let { uri ->
            runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }.getOrNull()
        } ?: "System default"
    }
    val alertSummary = when {
        state.preferences.soundEnabled && state.preferences.vibrationEnabled -> "Sound, vibration"
        state.preferences.soundEnabled -> "Sound"
        state.preferences.vibrationEnabled -> "Vibration"
        else -> "Off"
    }
    fun toggle(group: String) { expandedGroup = if (expandedGroup == group) null else group }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        PageTitle("Settings")
        Spacer(Modifier.height(20.dp))
        SettingsBranch("Timer", "${state.preferences.focusMinutes} / ${state.preferences.breakMinutes} min",
            expandedGroup == "timer", { toggle("timer") }) {
            SettingRow("Focus", "${state.preferences.focusMinutes} min", { editingDuration = TimerMode.FOCUS })
            SettingRow("Break", "${state.preferences.breakMinutes} min", { editingDuration = TimerMode.BREAK })
        }
        SettingsBranch("Alerts", alertSummary, expandedGroup == "alerts", { toggle("alerts") }) {
            SwitchRow("Sound", state.preferences.soundEnabled) { value ->
                model.act { model.repository.preferences(state.preferences.copy(soundEnabled = value)) }
            }
            if (state.preferences.soundEnabled) SettingRow("Sound", soundName, pickSound)
            SwitchRow("Vibration", state.preferences.vibrationEnabled) { value ->
                model.act { model.repository.preferences(state.preferences.copy(vibrationEnabled = value)) }
            }
            SettingRow("Notifications", if (notificationAllowed) "Allowed" else "Off",
                if (notificationAllowed) openNotificationSettings else requestNotifications)
            SettingRow("Precise alarms", if (exactAllowed) "Allowed" else "Off",
                if (exactAllowed) null else requestExact)
        }
        SettingsBranch("Tags", state.tags.count { !it.archived }.toString(), expandedGroup == "tags", { toggle("tags") }) {
            state.tags.filterNot { it.archived }.forEach { tag ->
                TagRowControl(tag, { editingTag = tag }) {
                    model.act { model.repository.saveTag(tag.copy(archived = true)) }
                }
            }
            SettingRow("Add tag", onClick = { addingTag = true })
            val archived = state.tags.filter { it.archived }
            if (archived.isNotEmpty()) SettingsBranch("Archived", archived.size.toString(), showArchived, { showArchived = !showArchived }) {
                archived.forEach { tag ->
                    TagRowControl(tag, { editingTag = tag }) {
                        model.act { model.repository.saveTag(tag.copy(archived = false)) }
                    }
                }
            }
        }
        SettingsBranch("Data", "${state.events.size} sessions", expandedGroup == "data", { toggle("data") }) {
            SettingRow("Export backup", onClick = export)
            SettingRow("Restore backup", onClick = restore)
            Text("Backups exclude the active timer. Keep a copy off your phone before a reset.",
                Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        SettingsBranch("About", "0.1.0", expandedGroup == "about", { toggle("about") }) {
            SettingRow("Appearance", "Light")
            SettingRow("Progress theme", "Rectangles")
            SettingRow("License", "MIT")
        }
    }
    editingDuration?.let { mode ->
        DurationDialog(state.preferences, mode, onClose = { editingDuration = null }) { preferences ->
            model.act { model.repository.preferences(preferences); editingDuration = null }
        }
    }
    if (addingTag || editingTag != null) TagDialog(state.tags, editingTag, onClose = { addingTag = false; editingTag = null }) { tag ->
        model.act { model.repository.saveTag(tag); addingTag = false; editingTag = null }
    }
}

@Composable
private fun SettingsBranch(
    title: String, summary: String, expanded: Boolean, onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .clickable(role = Role.Button, onClick = onToggle).heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f), tint = Ink)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(summary, Modifier.widthIn(max = 160.dp), style = MaterialTheme.typography.bodyMedium,
                color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (expanded) Row(Modifier.padding(start = 9.dp, bottom = 8.dp).height(IntrinsicSize.Min)) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(Track))
            Column(Modifier.weight(1f).padding(start = 22.dp), content = content)
        }
        HorizontalDivider(color = Track)
    }
}

@Composable
private fun SettingRow(title: String, value: String? = null, onClick: (() -> Unit)? = null) {
    val clickable = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Row(Modifier.fillMaxWidth().then(clickable).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        value?.let { Text(it, Modifier.widthIn(max = 150.dp), color = Muted,
            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (onClick != null) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = Muted)
    }
}

@Composable
private fun TagRowControl(tag: FocusTag, edit: () -> Unit, archive: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(role = Role.Button, onClick = edit).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(8.dp).background(Color(tag.color), CircleShape))
            Text(tag.name, style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClick = archive) {
            Icon(if (tag.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                if (tag.archived) "Restore ${tag.name}" else "Archive ${tag.name}", Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SwitchRow(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun DurationDialog(preferences: Preferences, mode: TimerMode, onClose: () -> Unit, onSave: (Preferences) -> Unit) {
    var minutes by remember { mutableStateOf((if (mode == TimerMode.FOCUS) preferences.focusMinutes else preferences.breakMinutes).toString()) }
    val minimum = if (mode == TimerMode.BREAK) 5 else 1
    val maximum = if (mode == TimerMode.BREAK) 30 else 1440
    val valid = (minutes.toIntOrNull() ?: 0) in minimum..maximum
    AlertDialog(onDismissRequest = onClose,
        title = { Text(if (mode == TimerMode.FOCUS) "Focus duration" else "Break duration") },
        text = {
            OutlinedTextField(minutes, { minutes = it }, label = { Text("Minutes") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = !valid, supportingText = if (!valid) ({ Text("$minimum–$maximum minutes") }) else null)
        },
        confirmButton = { TextButton(enabled = valid, onClick = {
            onSave(if (mode == TimerMode.FOCUS) preferences.copy(focusMinutes = minutes.toInt()) else preferences.copy(breakMinutes = minutes.toInt()))
        }) { Text("Save") } },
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
