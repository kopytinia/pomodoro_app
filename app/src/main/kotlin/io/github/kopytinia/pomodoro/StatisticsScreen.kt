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
import androidx.compose.ui.unit.dp
import io.github.kopytinia.pomodoro.core.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

@Composable
fun StatisticsScreen(state: AppSnapshot, model: MainViewModel) {
    val zone = ZoneId.systemDefault()
    var period by rememberSaveable { mutableIntStateOf(0) }
    var anchorEpoch by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var selectedEpoch by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var editing by remember { mutableStateOf<FocusEvent?>(null) }
    var adding by remember { mutableStateOf(false) }
    val anchor = LocalDate.ofEpochDay(anchorEpoch)
    val first = when (period) {
        0 -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        1 -> anchor.withDayOfMonth(1)
        else -> anchor.withDayOfYear(1)
    }
    val end = when (period) { 0 -> first.plusWeeks(1); 1 -> first.plusMonths(1); else -> first.plusYears(1) }
    val selected = LocalDate.ofEpochDay(selectedEpoch)
    LaunchedEffect(first, end) {
        if (selected < first || selected >= end) selectedEpoch = first.toEpochDay()
    }
    val totals = remember(state.events, first, end, zone) { History.dailyTotals(state.events, first, end, zone) }
    val scale = totals.values.maxOfOrNull { it.values.sum() }?.coerceAtLeast(60_000L) ?: 60_000L
    val dayEvents = remember(state.events, selected, zone) {
        state.events.filter { History.onDay(it, selected, zone) }.sortedByDescending { it.startMs }
    }
    val periodTitle = when (period) {
        0 -> "${first.format(DateTimeFormatter.ofPattern("d MMM"))} – ${end.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM yyyy"))}"
        1 -> first.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        else -> first.year.toString()
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { PageTitle("See your time grow", "Your progress.", "A day, a rectangle, a little more focus.") }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Week", "Month", "Year").forEachIndexed { index, label ->
                    FilterChip(selected = period == index, onClick = { period = index }, label = { Text(label) })
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { anchorEpoch = when (period) { 0 -> anchor.minusWeeks(1); 1 -> anchor.minusMonths(1); else -> anchor.minusYears(1) }.toEpochDay() }) {
                    Icon(Icons.Outlined.ChevronLeft, "Previous period")
                }
                Text(periodTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton(onClick = { anchorEpoch = when (period) { 0 -> anchor.plusWeeks(1); 1 -> anchor.plusMonths(1); else -> anchor.plusYears(1) }.toEpochDay() }) {
                    Icon(Icons.Outlined.ChevronRight, "Next period")
                }
            }
            TextButton(onClick = { anchorEpoch = LocalDate.now().toEpochDay(); selectedEpoch = anchorEpoch }) { Text("Back to today") }
        }
        item {
            SectionCard("Recorded focus") {
                Text(formatDuration(totals.values.sumOf { it.values.sum() }), style = MaterialTheme.typography.headlineLarge, color = Lime)
                Text("Top of scale: ${formatDuration(scale)} per day", style = MaterialTheme.typography.bodySmall, color = Muted)
                if (period != 2) {
                    totals.keys.toList().chunked(7).forEach { days ->
                        DayBars(days, totals, state.tags, scale, selected) { selectedEpoch = it.toEpochDay() }
                    }
                } else Text("Daily bars are grouped by month below.", color = Muted)
            }
        }
        if (period == 2) {
            items((1..12).toList()) { month ->
                SectionCard(Month.of(month).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())) {
                    DayBars(totals.keys.filter { it.monthValue == month }, totals, state.tags, scale, selected,
                        dense = true) { selectedEpoch = it.toEpochDay() }
                    Text("Tap a bar for its day's details", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(FocusTag("", "Untagged", 0xFF8992A6)) + state.tags).forEach { tag ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(8.dp).background(Color(tag.color), RoundedCornerShape(3.dp)))
                        Text(tag.name, style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(selected.format(DateTimeFormatter.ofPattern("EEEE, d MMM")), style = MaterialTheme.typography.titleMedium)
                    val duration = History.dailyTotals(state.events, selected, selected.plusDays(1), zone).getValue(selected).values.sum()
                    Text(formatDuration(duration), color = Lime)
                }
                FilledTonalButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, null); Text("Add") }
            }
        }
        if (dayEvents.isEmpty()) item {
            Text("No saved focus on this day yet. Start a timer or add a session you forgot to record.", color = Muted)
        }
        items(dayEvents, key = { it.id }) { event ->
            val tag = state.tags.find { it.id == event.tagId }
            Card(onClick = { editing = event }, colors = CardDefaults.cardColors(containerColor = Panel)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(42.dp).background(tag?.let { Color(it.color) } ?: Muted, RoundedCornerShape(4.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tag?.name ?: "Untagged focus", fontWeight = FontWeight.Medium)
                        val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
                        val from = Instant.ofEpochMilli(event.startMs).atZone(zone).format(timeFormat)
                        val to = Instant.ofEpochMilli(event.endMs).atZone(zone).format(timeFormat)
                        Text("$from – $to${if (event.intervals.size > 1) " · with pauses" else ""}", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(formatDuration(event.durationMs), color = Lime)
                    Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
                }
            }
        }
    }
    if (adding || editing != null) EventEditor(state, editing, selected, model) { adding = false; editing = null }
}

@Composable
private fun DayBars(
    days: List<LocalDate>, totals: Map<LocalDate, Map<String?, Long>>, tags: List<FocusTag>,
    scale: Long, selected: LocalDate, dense: Boolean = false, onSelect: (LocalDate) -> Unit,
) {
    val chartHeight = if (dense) 80.dp else 120.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 8.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { day ->
            val parts = totals[day].orEmpty()
            val sum = parts.values.sum()
            Column(Modifier.weight(1f).semantics {
                contentDescription = "${day}: ${formatDuration(sum)} of focus"
            }.clickable { onSelect(day) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(chartHeight).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (sum == 0L) Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0xFF394155), RoundedCornerShape(3.dp)))
                    else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Bottom) {
                        parts.entries.sortedBy { it.key.orEmpty() }.forEach { (tagId, duration) ->
                            Box(Modifier.fillMaxWidth().height((chartHeight.value * duration / scale).coerceAtLeast(1f).dp)
                                .background(tags.find { it.id == tagId }?.let { Color(it.color) } ?: Color(0xFF8992A6), RoundedCornerShape(if (dense) 2.dp else 5.dp)))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (!dense) Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall, color = if (day == selected) Lime else Muted)
                else Box(Modifier.size(3.dp).background(if (day == selected) Lime else Color.Transparent))
            }
        }
        if (days.size < 7 && !dense) repeat(7 - days.size) { Spacer(Modifier.weight(1f)) }
    }
}
