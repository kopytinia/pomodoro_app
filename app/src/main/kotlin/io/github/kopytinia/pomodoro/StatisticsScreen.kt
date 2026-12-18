package io.github.kopytinia.pomodoro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kopytinia.pomodoro.core.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(state: AppSnapshot, model: MainViewModel) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    var period by rememberSaveable { mutableIntStateOf(0) }
    var anchorEpoch by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var selectedEpoch by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var showDay by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FocusEvent?>(null) }
    var adding by remember { mutableStateOf(false) }
    val daySheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val anchor = LocalDate.ofEpochDay(anchorEpoch)
    val first = when (period) {
        0 -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        1 -> anchor.withDayOfMonth(1)
        else -> anchor.withDayOfYear(1)
    }
    val end = when (period) { 0 -> first.plusWeeks(1); 1 -> first.plusMonths(1); else -> first.plusYears(1) }
    val selected = LocalDate.ofEpochDay(selectedEpoch)
    val totals = remember(state.events, first, end, zone) { History.dailyTotals(state.events, first, end, zone) }
    val scale = totals.values.maxOfOrNull { it.values.sum() }?.coerceAtLeast(60_000L) ?: 60_000L
    val periodMinutes = totals.values.sumOf { it.values.sum() } / 60_000L
    val periodTitle = when (period) {
        0 -> "${first.format(DateTimeFormatter.ofPattern("d MMM"))} – ${end.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM yyyy"))}"
        1 -> first.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        else -> first.year.toString()
    }
    val selectDay: (LocalDate) -> Unit = { selectedEpoch = it.toEpochDay(); showDay = true }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("$periodMinutes min", style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { contentDescription = "$periodMinutes minutes of focus in this period" })
        when (period) {
            0 -> Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                totals.keys.forEach { day ->
                    DayBar(day, totals.getValue(day), state.tags, scale, today,
                        Modifier.weight(1f).fillMaxHeight(), weekday = true, onSelect = selectDay)
                }
            }
            1 -> MonthBars(first, totals, state.tags, scale, today, Modifier.weight(1f), selectDay)
            else -> Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                (1..12).chunked(3).forEach { months ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        months.forEach { month ->
                            val start = first.withMonth(month)
                            val days = totals.keys.filter { it.monthValue == month }
                            Column(Modifier.weight(1f).fillMaxHeight().semantics {
                                contentDescription = "${start.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${start.year}. Open month"
                            }.clickable { anchorEpoch = start.toEpochDay(); period = 1 },
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(start.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelLarge)
                                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                                    days.forEach { day ->
                                        FocusBar(totals.getValue(day), state.tags, scale, Modifier.weight(1f).fillMaxHeight())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                anchorEpoch = when (period) { 0 -> anchor.minusWeeks(1); 1 -> anchor.minusMonths(1); else -> anchor.minusYears(1) }.toEpochDay()
            }) { Icon(Icons.Outlined.ChevronLeft, "Previous period") }
            TextButton(onClick = { anchorEpoch = today.toEpochDay() }, modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColors(contentColor = Ink)) {
                Text(periodTitle, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { contentDescription = "$periodTitle. Return to current period" })
            }
            IconButton(onClick = {
                anchorEpoch = when (period) { 0 -> anchor.plusWeeks(1); 1 -> anchor.plusMonths(1); else -> anchor.plusYears(1) }.toEpochDay()
            }) { Icon(Icons.Outlined.ChevronRight, "Next period") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Week", "Month", "Year").forEachIndexed { index, label ->
                FilterChip(selected = period == index, onClick = { period = index }, label = { Text(label) })
            }
        }
    }
    if (showDay && !adding && editing == null) {
        ModalBottomSheet(onDismissRequest = { showDay = false }, sheetState = daySheet, containerColor = Panel) {
            DayDetails(state, selected, zone, onAdd = { adding = true }, onEdit = { editing = it })
        }
    }
    if (adding || editing != null) EventEditor(state, editing, selected, model) { adding = false; editing = null }
}

@Composable
private fun MonthBars(
    first: LocalDate, totals: Map<LocalDate, Map<String?, Long>>, tags: List<FocusTag>,
    scale: Long, today: LocalDate, modifier: Modifier, onSelect: (LocalDate) -> Unit,
) {
    val offset = first.dayOfWeek.value - 1
    val count = first.lengthOfMonth()
    val rows = (offset + count + 6) / 7
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayOfWeek.entries.forEach { day ->
                Text(day.getDisplayName(TextStyle.SHORT, Locale.getDefault()), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall, color = Muted, textAlign = TextAlign.Center)
            }
        }
        repeat(rows) { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(7) { column ->
                    val index = row * 7 + column - offset
                    if (index in 0 until count) {
                        val day = first.plusDays(index.toLong())
                        DayBar(day, totals.getValue(day), tags, scale, today, Modifier.weight(1f).fillMaxHeight(), onSelect = onSelect)
                    } else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DayBar(
    day: LocalDate, parts: Map<String?, Long>, tags: List<FocusTag>, scale: Long,
    today: LocalDate, modifier: Modifier, weekday: Boolean = false, onSelect: (LocalDate) -> Unit,
) {
    Column(modifier.semantics(mergeDescendants = true) {
        contentDescription = "$day: ${formatDuration(parts.values.sum())} of focus"
    }.clickable { onSelect(day) }, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FocusBar(parts, tags, scale, Modifier.fillMaxWidth().weight(1f))
        if (weekday) Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall, color = Muted)
        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall,
            fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal,
            color = if (day == today) Ink else Muted)
    }
}

@Composable
private fun FocusBar(parts: Map<String?, Long>, tags: List<FocusTag>, scale: Long, modifier: Modifier) {
    val sum = parts.values.sum()
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        if (sum == 0L) Box(Modifier.fillMaxWidth().height(3.dp).background(Track, RoundedCornerShape(3.dp)))
        else Column(Modifier.fillMaxWidth().fillMaxHeight((sum.toFloat() / scale).coerceIn(0f, 1f))) {
            parts.entries.filter { it.value > 0 }.sortedBy { it.key.orEmpty() }.forEach { (tagId, duration) ->
                Box(Modifier.fillMaxWidth().weight(duration.toFloat())
                    .background(tags.find { it.id == tagId }?.let { Color(it.color) } ?: Color(0xFF8992A6), RoundedCornerShape(3.dp)))
            }
        }
    }
}

@Composable
private fun DayDetails(state: AppSnapshot, day: LocalDate, zone: ZoneId, onAdd: () -> Unit, onEdit: (FocusEvent) -> Unit) {
    val parts = remember(state.events, day, zone) {
        History.dailyTotals(state.events, day, day.plusDays(1), zone).getValue(day)
    }
    val events = remember(state.events, day, zone) {
        state.events.filter { History.onDay(it, day, zone) }.sortedByDescending { it.startMs }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.7f)) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(day.format(DateTimeFormatter.ofPattern("EEEE, d MMM yyyy")), style = MaterialTheme.typography.titleMedium)
                        Text(formatDuration(parts.values.sum()), style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
            if (parts.isNotEmpty()) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    parts.entries.filter { it.value > 0 }.sortedBy { it.key.orEmpty() }.forEach { (tagId, duration) ->
                        val tag = state.tags.find { it.id == tagId }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(8.dp).background(tag?.let { Color(it.color) } ?: Color(0xFF8992A6), RoundedCornerShape(3.dp)))
                            Text("${tag?.name ?: "Untagged"} · ${formatDuration(duration)}", style = MaterialTheme.typography.labelSmall, color = Muted)
                        }
                    }
                }
            }
            if (events.isEmpty()) item { Text("No sessions", color = Muted) }
            items(events, key = { it.id }) { event ->
                val tag = state.tags.find { it.id == event.tagId }
                val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
                val from = Instant.ofEpochMilli(event.startMs).atZone(zone).format(timeFormat)
                val to = Instant.ofEpochMilli(event.endMs).atZone(zone).format(timeFormat)
                Row(Modifier.fillMaxWidth().clickable { onEdit(event) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(36.dp).background(tag?.let { Color(it.color) } ?: Muted, RoundedCornerShape(4.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tag?.name ?: "Untagged", fontWeight = FontWeight.Medium)
                        Text("$from – $to", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(formatDuration(event.durationMs))
                    Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = onAdd, enabled = day <= LocalDate.now(zone)) { Icon(Icons.Outlined.Add, "Add focus event") }
        }
    }
}
