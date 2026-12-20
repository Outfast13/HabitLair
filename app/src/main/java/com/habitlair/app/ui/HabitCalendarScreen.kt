@file:OptIn(ExperimentalMaterial3Api::class)

package com.habitlair.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.habitlair.app.data.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private enum class DayState { NONE, DONE, PARTIAL, MISSED, PENDING, FUTURE }

/** How many of the habits were due on [day] and how many of those were done. */
private fun counts(list: List<HabitUi>, day: Long): Pair<Int, Int> {
    var scheduled = 0
    var done = 0
    for (ui in list) {
        val isDone = day in ui.days
        // "N days per period" habits have no fixed days, so only the days you did them show up
        val due = ui.habit.repeatType != Repeat.PER_PERIOD && ui.habit.isScheduled(day) && day >= Dates.fromMillis(ui.habit.createdAt)
        if (due || isDone) { scheduled++; if (isDone) done++ }
    }
    return scheduled to done
}

private fun stateFor(list: List<HabitUi>, day: Long, today: Long): Pair<DayState, String> {
    val (scheduled, done) = counts(list, day)
    if (scheduled == 0) return DayState.NONE to ""
    val state = when {
        done == scheduled -> DayState.DONE
        day > today -> DayState.FUTURE
        day == today -> if (done > 0) DayState.PARTIAL else DayState.PENDING
        done > 0 -> DayState.PARTIAL
        else -> DayState.MISSED
    }
    return state to "$done/$scheduled"
}

/** Month calendar: which days each habit (or all habits together) was done, partly done, missed or still to do. */
@Composable
fun HabitCalendarScreen(nav: NavController) {
    val vm = appViewModel { HabitViewModel(it) }
    val container = LocalContainer.current
    val habits by vm.habits.collectAsStateWithLifecycle()
    val today = Dates.today()
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    var habitId by rememberSaveable { mutableLongStateOf(0L) }       // 0 = all habits
    var selected by rememberSaveable { mutableLongStateOf(today) }
    val ym = YearMonth.now().plusMonths(monthOffset.toLong())
    val scope = if (habitId == 0L) habits else habits.filter { it.habit.id == habitId }
    val monthFmt = remember { DateTimeFormatter.ofPattern("MMMM yyyy") }

    val first = ym.atDay(1)
    val lead = first.dayOfWeek.value - 1
    val len = ym.lengthOfMonth()
    val rows = (lead + len + 6) / 7

    var sched = 0
    var doneCount = 0
    for (d in 1..len) {
        val day = ym.atDay(d).toEpochDay()
        if (day <= today) { val (a, b) = counts(scope, day); sched += a; doneCount += b }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0), title = { Text("Habit calendar") },
                navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { pv ->
        LazyColumn(Modifier.padding(pv), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(habitId == 0L, { habitId = 0L }, { Text("All habits") }) }
                    items(habits, key = { it.habit.id }) { ui -> FilterChip(habitId == ui.habit.id, { habitId = ui.habit.id }, { Text(ui.habit.name) }) }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ monthOffset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                    Text(ym.format(monthFmt), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    IconButton({ monthOffset++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row { Dates.dayShort.forEach { Text(it.take(2), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                    for (r in 0 until rows) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (c in 0 until 7) {
                                val dayNum = r * 7 + c - lead + 1
                                if (dayNum < 1 || dayNum > len) { Spacer(Modifier.weight(1f).aspectRatio(1f)); continue }
                                val day = ym.atDay(dayNum).toEpochDay()
                                val (st, label) = stateFor(scope, day, today)
                                val bg = when (st) {
                                    DayState.DONE -> MaterialTheme.colorScheme.primary
                                    DayState.PARTIAL -> MaterialTheme.colorScheme.tertiaryContainer
                                    DayState.MISSED -> MaterialTheme.colorScheme.errorContainer
                                    DayState.PENDING -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    DayState.FUTURE -> MaterialTheme.colorScheme.surfaceContainerLow
                                    DayState.NONE -> Color.Transparent
                                }
                                val fg = when (st) {
                                    DayState.DONE -> MaterialTheme.colorScheme.onPrimary
                                    DayState.PARTIAL -> MaterialTheme.colorScheme.onTertiaryContainer
                                    DayState.MISSED -> MaterialTheme.colorScheme.onErrorContainer
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                                Surface(
                                    onClick = { selected = day }, shape = RoundedCornerShape(12.dp), color = bg,
                                    border = if (day == selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else if (day == today) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                                    modifier = Modifier.weight(1f).aspectRatio(1f)
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Text("$dayNum", style = MaterialTheme.typography.titleSmall, color = fg)
                                        if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.85f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Legend(MaterialTheme.colorScheme.primary, "Done")
                    Legend(MaterialTheme.colorScheme.tertiaryContainer, "Partly")
                    Legend(MaterialTheme.colorScheme.errorContainer, "Missed")
                    Legend(MaterialTheme.colorScheme.surfaceContainerHighest, "To do")
                }
            }
            item {
                val pct = if (sched == 0) 0 else doneCount * 100 / sched
                Text("This month: $doneCount of $sched done ($pct%)", style = MaterialTheme.typography.titleMedium)
            }
            item {
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Dates.fmtDate(selected), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    TextButton({ container.jumpDay.value = selected; nav.goTab("today") }) { Text("Open in Today") }
                }
            }
            val dayList = scope.filter { ui ->
                (ui.habit.repeatType != Repeat.PER_PERIOD && ui.habit.isScheduled(selected) && selected >= Dates.fromMillis(ui.habit.createdAt)) || selected in ui.days
            }
            if (dayList.isEmpty()) item { Text("No habits were scheduled on this day.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(dayList, key = { "d${it.habit.id}" }) { ui ->
                val h = ui.habit
                val isDone = selected in ui.days
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(h.icon, Color(h.colorHex), 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.name, style = MaterialTheme.typography.bodyLarge)
                        val detail = when (h.type) {
                            HabitType.NUMERIC, HabitType.TIMER -> h.progressLabel(ui.valueOn(selected))
                            HabitType.CHECKLIST -> "${ui.subsDoneOn(selected)} of ${ui.subs.size} items"
                            else -> if (isDone) "Done" else if (selected < today) "Missed" else "Not done yet"
                        }
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (h.type == HabitType.YES_NO && selected <= today) {
                        // fix up the past: tap to mark a day done or not done
                        IconButton({ vm.toggle(h.id, selected) }) {
                            Icon(if (isDone) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, if (isDone) "Mark as not done" else "Mark as done",
                                tint = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        }
                    } else {
                        Icon(if (isDone) Icons.Filled.CheckCircle else Icons.Filled.Cancel, null,
                            tint = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
