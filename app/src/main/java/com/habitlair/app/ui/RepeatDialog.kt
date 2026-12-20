@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.habitlair.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.habitlair.app.data.Dates
import com.habitlair.app.data.Repeat
import com.habitlair.app.data.RepeatSpec
import java.time.LocalDate

private val options = listOf(
    Repeat.EVERY_DAY to "Every day",
    Repeat.WEEKDAYS to "Specific days of the week",
    Repeat.MONTH_DAYS to "Specific days of the month",
    Repeat.YEAR_DAYS to "Specific days of the year",
    Repeat.PER_PERIOD to "Some days per period",
    Repeat.EVERY_N to "Repeat"
)

/** "How often do you want to do it?": every day, weekdays, month days, year days, N days per period, or every N units. */
@Composable
fun RepeatDialog(initial: RepeatSpec, onConfirm: (RepeatSpec) -> Unit, onDismiss: () -> Unit) {
    var type by remember { mutableIntStateOf(initial.type) }
    var daysMask by remember { mutableIntStateOf(if (initial.daysMask == 0) 127 else initial.daysMask) }
    var monthMask by remember { mutableLongStateOf(initial.monthMask) }
    val yearDays = remember { mutableStateListOf<String>().apply { addAll(initial.yearDays.split(',').filter { it.isNotBlank() }) } }
    var perCount by remember { mutableStateOf(if (initial.type == Repeat.PER_PERIOD) initial.value.toString() else "3") }
    var perUnit by remember { mutableIntStateOf(if (initial.type == Repeat.PER_PERIOD && initial.unit != Repeat.UNIT_DAY) initial.unit else Repeat.UNIT_WEEK) }
    var everyN by remember { mutableStateOf(if (initial.type == Repeat.EVERY_N) initial.value.toString() else "2") }
    var everyUnit by remember { mutableIntStateOf(if (initial.type == Repeat.EVERY_N) initial.unit else Repeat.UNIT_DAY) }
    var flexible by remember { mutableStateOf(initial.flexible) }
    var startDay by remember { mutableLongStateOf(if (initial.startDay != 0L) initial.startDay else Dates.today()) }
    var addDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun confirm() {
        val n = everyN.toIntOrNull() ?: 0
        val c = perCount.toIntOrNull() ?: 0
        when {
            type == Repeat.WEEKDAYS && daysMask == 0 -> error = "Pick at least one day of the week"
            type == Repeat.MONTH_DAYS && monthMask == 0L -> error = "Pick at least one day of the month"
            type == Repeat.YEAR_DAYS && yearDays.isEmpty() -> error = "Add at least one date"
            type == Repeat.PER_PERIOD && c < 1 -> error = "Enter how many days"
            type == Repeat.EVERY_N && n < 1 -> error = "Enter a number above zero"
            else -> onConfirm(
                when (type) {
                    Repeat.WEEKDAYS -> RepeatSpec(type = type, daysMask = daysMask)
                    Repeat.MONTH_DAYS -> RepeatSpec(type = type, monthMask = monthMask)
                    Repeat.YEAR_DAYS -> RepeatSpec(type = type, yearDays = yearDays.sorted().joinToString(","))
                    Repeat.PER_PERIOD -> RepeatSpec(type = type, value = c, unit = perUnit)
                    Repeat.EVERY_N -> RepeatSpec(type = type, value = n, unit = everyUnit, flexible = flexible, startDay = startDay)
                    else -> RepeatSpec()
                }
            )
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("How often do you want to do it?", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
                    options.forEach { (t, label) ->
                        Row(Modifier.fillMaxWidth().clickable { type = t; error = null }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(type == t, onClick = null)
                            Spacer(Modifier.width(14.dp))
                            Text(label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    when (type) {
                        Repeat.WEEKDAYS -> DaysPicker(daysMask) { daysMask = it }
                        Repeat.MONTH_DAYS -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            (1..31).forEach { d ->
                                val bit = 1L shl (d - 1)
                                FilterChip((monthMask and bit) != 0L, { monthMask = monthMask xor bit }, { Text("$d") })
                            }
                            val last = 1L shl Repeat.LAST_DAY_BIT
                            FilterChip((monthMask and last) != 0L, { monthMask = monthMask xor last }, { Text("Last day") })
                        }
                        Repeat.YEAR_DAYS -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                yearDays.sorted().forEach { key ->
                                    val p = key.split('-')
                                    val label = java.time.Month.of((p.getOrNull(0)?.toIntOrNull() ?: 1).coerceIn(1, 12))
                                        .getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) + " " + (p.getOrNull(1)?.toIntOrNull() ?: 1)
                                    InputChip(false, { yearDays.remove(key) }, { Text(label) }, trailingIcon = { Icon(Icons.Filled.Close, "Remove date", Modifier.size(16.dp)) })
                                }
                            }
                            OutlinedButton({ addDate = true }) { Text("Add a date") }
                        }
                        Repeat.PER_PERIOD -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(perCount, { perCount = it.filter(Char::isDigit).take(3); error = null }, singleLine = true, modifier = Modifier.width(90.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                                Text(if (perCount == "1") "day per" else "days per", style = MaterialTheme.typography.titleMedium)
                            }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                listOf("Week" to Repeat.UNIT_WEEK, "Month" to Repeat.UNIT_MONTH, "Year" to Repeat.UNIT_YEAR).forEachIndexed { i, (l, u) ->
                                    SegmentedButton(perUnit == u, { perUnit = u }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                                }
                            }
                            Text("It is shown every day of the period until you have done it that many times.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Repeat.EVERY_N -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Every", style = MaterialTheme.typography.titleLarge)
                                    OutlinedTextField(everyN, { everyN = it.filter(Char::isDigit).take(3); error = null }, singleLine = true, modifier = Modifier.width(84.dp),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                                    Text(listOf("day", "week", "month", "year")[everyUnit] + if (everyN == "1") "" else "s", style = MaterialTheme.typography.titleLarge)
                                }
                            }
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                listOf("Days", "Weeks", "Months", "Years").forEachIndexed { i, l ->
                                    SegmentedButton(everyUnit == i, { everyUnit = i }, SegmentedButtonDefaults.itemShape(i, 4)) { Text(l) }
                                }
                            }
                            Row(Modifier.fillMaxWidth().clickable { flexible = !flexible }, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Flexible", style = MaterialTheme.typography.titleMedium)
                                    Text("It will be shown each day until completed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Checkbox(flexible, { flexible = it })
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Alternate days", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Switch(everyN == "2" && everyUnit == Repeat.UNIT_DAY, { on -> if (on) { everyN = "2"; everyUnit = Repeat.UNIT_DAY } else everyN = "1" })
                            }
                            DateField("Starts on", startDay) { startDay = it ?: Dates.today() }
                        }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onDismiss) { Text("CLOSE") }
                    TextButton({ confirm() }) { Text("CONFIRM") }
                }
            }
        }
    }
    if (addDate) {
        val st = rememberDatePickerState(initialSelectedDateMillis = Dates.today() * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { addDate = false },
            confirmButton = {
                TextButton({
                    st.selectedDateMillis?.let {
                        val d = LocalDate.ofEpochDay(Math.floorDiv(it, 86_400_000L))
                        val key = "%02d-%02d".format(d.monthValue, d.dayOfMonth)
                        if (key !in yearDays) yearDays.add(key)
                        error = null
                    }
                    addDate = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton({ addDate = false }) { Text("Cancel") } }
        ) { DatePicker(st) }
    }
}
