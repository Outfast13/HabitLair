package com.habitlair.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDate

object Owner { const val HABIT = "habit"; const val TASK = "task"; const val JOURNAL = "journal" }
object MediaKind { const val PHOTO = "PHOTO"; const val AUDIO = "AUDIO"; const val VIDEO = "VIDEO"; const val FILE = "FILE" }
/** How often a habit is due. */
object Repeat {
    const val EVERY_DAY = 0
    const val WEEKDAYS = 1
    const val MONTH_DAYS = 2
    const val YEAR_DAYS = 3
    const val PER_PERIOD = 4
    const val EVERY_N = 5
    const val UNIT_DAY = 0
    const val UNIT_WEEK = 1
    const val UNIT_MONTH = 2
    const val UNIT_YEAR = 3
    const val LAST_DAY_BIT = 31
}

object HabitType { const val YES_NO = 0; const val NUMERIC = 1; const val TIMER = 2; const val CHECKLIST = 3 }
object IconKeys {
    val all = listOf(
        "check", "health", "study", "rest", "chat", "fitness", "book", "water",
        "sleep", "code", "run", "music", "heart", "food", "work", "star"
    )
}

@Serializable
@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: Long = 0xFF7CB342
)

@Serializable
@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String = "check",
    val colorHex: Long = 0xFF7CB342,
    val categoryId: Long? = null,
    val timeMinutes: Int? = null,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val daysMask: Int = 127,
    val notes: String = "",
    val reminder: Boolean = true,
    val archived: Boolean = false,
    /** HabitType: yes/no, numeric value, timer or checklist. */
    val type: Int = 0,
    /** Numeric amount, or minutes for a timer habit. */
    val target: Double = 1.0,
    /** 0 = reach at least the target, 1 = stay at or below it (a limit). */
    val limitMode: Int = 0,
    val unit: String = "",
    /** Repeat.* : every day, weekdays, month days, year days, N days per period, or every N units. */
    val repeatType: Int = 0,
    /** Days per period (PER_PERIOD) or the N of "every N units" (EVERY_N). */
    val repeatValue: Int = 1,
    val repeatUnit: Int = 0,
    /** Bit 0..30 = day 1..31 of the month, bit 31 = last day of the month. */
    val monthMask: Long = 0,
    /** Comma separated "MM-dd" dates. */
    val yearDays: String = "",
    /** "Shown each day until completed" for EVERY_N habits. */
    val flexible: Boolean = false,
    /** First due day for EVERY_N habits (epoch day); 0 = the day it was created. */
    val startDay: Long = 0,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "habit_completions",
    foreignKeys = [ForeignKey(entity = Habit::class, parentColumns = ["id"], childColumns = ["habitId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["habitId", "epochDay"], unique = true)]
)
data class HabitCompletion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val epochDay: Long
)

@Serializable
@Entity(tableName = "habit_progress")
data class HabitProgress(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val epochDay: Long,
    val value: Double
)

@Serializable
@Entity(tableName = "habit_subs")
data class HabitSub(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val title: String,
    val sortOrder: Int = 0
)

@Serializable
@Entity(tableName = "habit_sub_done")
data class HabitSubDone(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subId: Long,
    val epochDay: Long
)

@Serializable
@Entity(tableName = "tasks")
data class TaskItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** 0 low, 1 medium, 2 high */
    val priority: Int = 1,
    val dueEpochDay: Long? = null,
    val dueMinutes: Int? = null,
    /** Comma separated. */
    val tags: String = "",
    val done: Boolean = false,
    val doneAt: Long? = null,
    val habitId: Long? = null,
    val parentId: Long? = null,
    val estimateMinutes: Int? = null,
    val reminder: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "journal")
data class JournalEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val title: String = "",
    val body: String = "",
    val mood: Int = 3,
    val tags: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "pomodoro_sessions")
data class PomodoroSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val minutes: Int,
    /** FOCUS, SHORT or LONG */
    val kind: String,
    val habitId: Long? = null,
    val taskId: Long? = null,
    val completed: Boolean = true
)

@Serializable
@Entity(tableName = "pomodoro_presets")
data class PomodoroPreset(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val focusMin: Int = 25,
    val breakMin: Int = 5,
    val cycles: Int = 4
)

@Entity(tableName = "attachments", indices = [Index(value = ["ownerType", "ownerId"])])
data class Attachment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ownerType: String,
    val ownerId: Long,
    val kind: String,
    val path: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class AttachmentChanges(val added: List<Attachment> = emptyList(), val removed: List<Attachment> = emptyList())

private fun Habit.dueByInterval(day: Long): Boolean {
    val start = if (startDay != 0L) startDay else Dates.fromMillis(createdAt)
    if (day < start) return false
    val n = repeatValue.coerceAtLeast(1)
    return when (repeatUnit) {
        Repeat.UNIT_WEEK -> (day - start) % (7L * n) == 0L
        Repeat.UNIT_MONTH -> {
            val s = LocalDate.ofEpochDay(start)
            val d = LocalDate.ofEpochDay(day)
            val months = (d.year - s.year) * 12 + (d.monthValue - s.monthValue)
            months % n == 0 && d.dayOfMonth == minOf(s.dayOfMonth, d.lengthOfMonth())
        }
        Repeat.UNIT_YEAR -> {
            val s = LocalDate.ofEpochDay(start)
            val d = LocalDate.ofEpochDay(day)
            (d.year - s.year) % n == 0 && d.monthValue == s.monthValue && d.dayOfMonth == minOf(s.dayOfMonth, d.lengthOfMonth())
        }
        else -> (day - start) % n == 0L
    }
}

/** Strictly due on this day, following the repeat rule. */
fun Habit.isScheduled(epochDay: Long): Boolean = when (repeatType) {
    Repeat.WEEKDAYS -> {
        // 1970-01-01 was a Thursday, so (epochDay + 3) mod 7 gives Monday = 0 without allocating a LocalDate.
        val bit = Math.floorMod(epochDay + 3, 7L).toInt()
        (daysMask and (1 shl bit)) != 0
    }
    Repeat.MONTH_DAYS -> {
        val d = LocalDate.ofEpochDay(epochDay)
        val hit = (monthMask and (1L shl (d.dayOfMonth - 1))) != 0L
        val last = (monthMask and (1L shl Repeat.LAST_DAY_BIT)) != 0L && d.dayOfMonth == d.lengthOfMonth()
        hit || last
    }
    Repeat.YEAR_DAYS -> {
        val d = LocalDate.ofEpochDay(epochDay)
        val key = "%02d-%02d".format(d.monthValue, d.dayOfMonth)
        yearDays.split(',').any { it.trim() == key }
    }
    Repeat.PER_PERIOD -> true
    Repeat.EVERY_N -> dueByInterval(epochDay)
    else -> true
}

/** Whether the habit should be listed on [day]: due that day, or flexible and still waiting to be completed. */
fun Habit.isShownOn(day: Long, done: Set<Long>): Boolean {
    if (isScheduled(day)) return true
    if (repeatType == Repeat.EVERY_N && flexible) {
        var d = day - 1
        val limit = day - 400
        while (d >= limit) {
            if (isScheduled(d)) return (d..day).none { it in done }
            d--
        }
    }
    return false
}

/** The week, month or year (as epoch days) that contains [day]; a single day for other habits. */
fun Habit.periodRange(day: Long): LongRange {
    val d = LocalDate.ofEpochDay(day)
    return when (repeatUnit) {
        Repeat.UNIT_WEEK -> { val m = d.with(java.time.DayOfWeek.MONDAY); m.toEpochDay()..m.plusDays(6).toEpochDay() }
        Repeat.UNIT_MONTH -> d.withDayOfMonth(1).toEpochDay()..d.withDayOfMonth(d.lengthOfMonth()).toEpochDay()
        Repeat.UNIT_YEAR -> d.withDayOfYear(1).toEpochDay()..d.withDayOfYear(d.lengthOfYear()).toEpochDay()
        else -> day..day
    }
}

fun Habit.periodDoneCount(day: Long, done: Set<Long>): Int {
    val r = periodRange(day)
    return done.count { it in r }
}

private fun unitName(u: Int, n: Int): String {
    val base = when (u) { Repeat.UNIT_WEEK -> "week"; Repeat.UNIT_MONTH -> "month"; Repeat.UNIT_YEAR -> "year"; else -> "day" }
    return if (n == 1) base else base + "s"
}

/** Human readable repeat rule, e.g. "Mon Wed Fri" or "Every 2 days (flexible)". */
fun Habit.repeatSummary(): String = when (repeatType) {
    Repeat.WEEKDAYS -> Dates.daysLabel(daysMask)
    Repeat.MONTH_DAYS -> {
        val days = (0..30).filter { (monthMask and (1L shl it)) != 0L }.map { (it + 1).toString() } +
            (if ((monthMask and (1L shl Repeat.LAST_DAY_BIT)) != 0L) listOf("last") else emptyList())
        if (days.isEmpty()) "No days chosen" else "Day " + days.joinToString(", ") + " of the month"
    }
    Repeat.YEAR_DAYS -> {
        val list = yearDays.split(',').filter { it.isNotBlank() }
        if (list.isEmpty()) "No dates chosen" else list.joinToString(", ") {
            val p = it.split('-')
            val m = p.getOrNull(0)?.toIntOrNull() ?: 1
            val dd = p.getOrNull(1)?.toIntOrNull() ?: 1
            java.time.Month.of(m.coerceIn(1, 12)).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) + " " + dd
        }
    }
    Repeat.PER_PERIOD -> "$repeatValue ${if (repeatValue == 1) "day" else "days"} per ${unitName(repeatUnit, 1)}"
    Repeat.EVERY_N -> (if (repeatValue <= 1) "Every ${unitName(repeatUnit, 1)}" else "Every $repeatValue ${unitName(repeatUnit, repeatValue)}") + (if (flexible) " (flexible)" else "")
    else -> "Every day"
}

/** Builds the habit fields for a repeat rule chosen in the editor or by the AI. */
data class RepeatSpec(
    val type: Int = Repeat.EVERY_DAY, val daysMask: Int = 127, val monthMask: Long = 0, val yearDays: String = "",
    val value: Int = 1, val unit: Int = 0, val flexible: Boolean = false, val startDay: Long = 0
)

fun Habit.repeatSpec() = RepeatSpec(repeatType, daysMask, monthMask, yearDays, repeatValue, repeatUnit, flexible, startDay)

fun Habit.withRepeat(r: RepeatSpec): Habit = copy(
    repeatType = r.type, daysMask = if (r.type == Repeat.WEEKDAYS) r.daysMask else if (daysMask == 0) 127 else daysMask,
    monthMask = r.monthMask, yearDays = r.yearDays, repeatValue = r.value.coerceAtLeast(1), repeatUnit = r.unit,
    flexible = r.flexible, startDay = r.startDay
)

/** Repeat rule for the old "weekday mask" only form. */
fun repeatForMask(mask: Int): RepeatSpec = if (mask == 127) RepeatSpec() else RepeatSpec(type = Repeat.WEEKDAYS, daysMask = mask)

fun String.tagList(): List<String> = split(',').map { it.trim() }.filter { it.isNotEmpty() }

@Serializable
@Entity(tableName = "chat_messages")
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "user" or "assistant" */
    val role: String,
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
    val proposalJson: String? = null,
    /** none, pending, applied, dismissed, undone */
    val proposalStatus: String = "none",
    val changeId: Long? = null,
    val sessionId: Long = 0,
    /** Attached files, one per line: kind TAB path TAB name */
    val attachments: String = "",
    val replyToId: Long? = null
)

@Serializable
@Entity(tableName = "chat_sessions")
data class ChatSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "ai_changes")
data class AiChange(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val summary: String,
    val inverseJson: String,
    val undone: Boolean = false
)

/** Step used by the + / − buttons of a numeric habit. */
val Habit.step: Double
    get() = when {
        target >= 1000 -> 100.0
        target >= 100 -> 10.0
        target >= 20 -> 5.0
        else -> 1.0
    }

fun fmtNum(d: Double): String = if (d == Math.floor(d) && d < 1e9) d.toLong().toString() else "%.1f".format(d)

fun fmtDuration(minutes: Double): String {
    val total = Math.round(minutes * 60.0).toInt().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Text like "3 / 8 glasses" or "12:30 / 30:00 max" for the progress chip. */
fun Habit.progressLabel(value: Double): String {
    val limit = if (limitMode == 1) " max" else ""
    return when (type) {
        HabitType.NUMERIC -> fmtNum(value) + " / " + fmtNum(target) + (if (unit.isBlank()) "" else " $unit") + limit
        HabitType.TIMER -> fmtDuration(value) + " / " + fmtDuration(target) + limit
        else -> ""
    }
}
