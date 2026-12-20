package com.habitlair.app.ai

import com.habitlair.app.data.Dates
import com.habitlair.app.data.HabitType
import com.habitlair.app.data.IconKeys
import com.habitlair.app.data.Repeat
import com.habitlair.app.data.RepeatSpec
import kotlinx.serialization.json.*

data class HabitPlan(
    val name: String, val timeMinutes: Int?, val daysMask: Int, val icon: String, val notes: String,
    val type: Int = HabitType.YES_NO, val target: Double = 1.0, val limit: Boolean = false, val unit: String = "",
    val items: List<String> = emptyList(), val repeat: RepeatSpec? = null, val reminder: Boolean? = null
)
data class SubtaskPlan(val title: String, val estimateMinutes: Int?)
data class TaskPlan(
    val title: String, val priority: Int, val dueInDays: Int?, val estimateMinutes: Int?,
    val subtasks: List<SubtaskPlan> = emptyList(), val notes: String = "", val timeMinutes: Int? = null,
    val tags: String = "", val reminder: Boolean? = null
)
data class PomodoroPlan(val label: String, val focusMinutes: Int, val breakMinutes: Int, val cycles: Int)
data class JournalPlan(val daysAgo: Int, val title: String, val body: String, val mood: Int, val tags: String)

/** What the preview-before-import sheet shows, and what gets written into Room. */
data class ImportBundle(
    val habits: List<HabitPlan> = emptyList(),
    val tasks: List<TaskPlan> = emptyList(),
    val presets: List<PomodoroPlan> = emptyList(),
    /** When set, `tasks` are inserted as sub-tasks of this task. */
    val parentTaskId: Long? = null
) {
    val isEmpty get() = habits.isEmpty() && tasks.isEmpty() && presets.isEmpty()
}

class AiParseException(message: String) : Exception(message)

object AiParser {
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    fun extract(raw: String): JsonElement {
        var t = raw.trim()
        Regex("```(?:json|JSON)?\\s*([\\s\\S]*?)```").find(t)?.let { t = it.groupValues[1].trim() }
        val s = t.indexOfFirst { it == '{' || it == '[' }
        if (s < 0) throw AiParseException("No JSON found in the AI response.")
        val close = if (t[s] == '{') '}' else ']'
        val e = t.lastIndexOf(close)
        if (e <= s) throw AiParseException("The JSON in the AI response is cut off.")
        val body = t.substring(s, e + 1).replace(Regex(",\\s*([}\\]])"), "$1")
        return try {
            json.parseToJsonElement(body)
        } catch (ex: Exception) {
            throw AiParseException("Malformed JSON: ${ex.message?.take(120)}")
        }
    }

    private fun JsonObject.str(k: String): String? =
        (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.let {
        it.intOrNull ?: it.doubleOrNull?.toInt() ?: it.contentOrNull?.trim()?.toIntOrNull()
    }

    private fun JsonObject.dbl(k: String): Double? = (this[k] as? JsonPrimitive)?.let {
        it.doubleOrNull ?: it.contentOrNull?.trim()?.replace(',', '.')?.toDoubleOrNull()
    }

    private fun JsonObject.long(k: String): Long? = (this[k] as? JsonPrimitive)?.let {
        it.longOrNull ?: it.doubleOrNull?.toLong() ?: it.contentOrNull?.trim()?.toLongOrNull()
    }

    private fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.let {
        it.booleanOrNull ?: it.contentOrNull?.lowercase()?.let { v -> v == "true" || v == "yes" }
    }

    private fun JsonObject.arr(vararg keys: String): List<JsonElement> =
        keys.firstNotNullOfOrNull { (this[it] as? JsonArray)?.toList() } ?: emptyList()

    private fun asObject(root: JsonElement, arrayKey: String): JsonObject = when (root) {
        is JsonObject -> root
        is JsonArray -> buildJsonObject { put(arrayKey, root) }
        else -> throw AiParseException("Unexpected JSON shape.")
    }

    fun parseTime(s: String?): Int? {
        val m = Regex("^(\\d{1,2})(?::(\\d{2}))?\\s*([aApP][mM])?$").find(s?.trim() ?: return null) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        val ap = m.groupValues[3].lowercase()
        if (ap == "pm" && h < 12) h += 12
        if (ap == "am" && h == 12) h = 0
        return if (h in 0..23 && min in 0..59) h * 60 + min else null
    }

    private val dayKeys = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

    fun parseDays(el: JsonElement?): Int {
        fun word(w: String): Int = when (val k = w.trim().lowercase()) {
            "daily", "everyday", "every day", "all" -> 127
            "weekdays", "weekday" -> 31
            "weekends", "weekend" -> 96
            else -> dayKeys.indexOf(k.take(3)).takeIf { it >= 0 }?.let { 1 shl it }
                ?: k.toIntOrNull()?.takeIf { it in 1..7 }?.let { 1 shl (it - 1) } ?: 0
        }
        val mask = when (el) {
            is JsonArray -> el.fold(0) { acc, e -> acc or word((e as? JsonPrimitive)?.contentOrNull ?: "") }
            is JsonPrimitive -> el.contentOrNull?.split(',', ' ', '/')?.filter { it.isNotBlank() }?.fold(0) { a, w -> a or word(w) } ?: 0
            else -> 0
        }
        return if (mask == 0) 127 else mask
    }

    private fun unitOf(s: String?): Int = when (s?.lowercase()?.trim()?.removeSuffix("s")) {
        "week" -> Repeat.UNIT_WEEK
        "month" -> Repeat.UNIT_MONTH
        "year" -> Repeat.UNIT_YEAR
        else -> Repeat.UNIT_DAY
    }

    /** Reads {"kind": "...", ...}; returns null when there is no (valid) repeat rule. */
    private fun parseRepeat(o: JsonObject): RepeatSpec? {
        val r = o["repeat"] as? JsonObject ?: return null
        return when (r.str("kind")?.lowercase()?.replace(' ', '_')) {
            "every_day", "daily", "day" -> RepeatSpec()
            "weekdays", "days_of_week", "weekly", "week_days" -> RepeatSpec(type = Repeat.WEEKDAYS, daysMask = parseDays(r["days"]))
            "month_days", "days_of_month", "monthly" -> {
                var mask = 0L
                r.arr("monthDays", "days").forEach { e ->
                    val txt = (e as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
                    val n = txt?.toIntOrNull()
                    if (txt == "last") mask = mask or (1L shl Repeat.LAST_DAY_BIT)
                    else if (n != null && n in 1..31) mask = mask or (1L shl (n - 1))
                }
                if (mask == 0L) null else RepeatSpec(type = Repeat.MONTH_DAYS, monthMask = mask)
            }
            "year_days", "days_of_year", "yearly", "dates" -> {
                val list = r.arr("yearDays", "dates").mapNotNull { e ->
                    val m = Regex("(\\d{1,2})\\D+(\\d{1,2})").find((e as? JsonPrimitive)?.contentOrNull ?: "") ?: return@mapNotNull null
                    val mm = m.groupValues[1].toInt(); val dd = m.groupValues[2].toInt()
                    if (mm in 1..12 && dd in 1..31) "%02d-%02d".format(mm, dd) else null
                }.distinct()
                if (list.isEmpty()) null else RepeatSpec(type = Repeat.YEAR_DAYS, yearDays = list.joinToString(","))
            }
            "per_period", "some_days", "days_per_period" ->
                RepeatSpec(type = Repeat.PER_PERIOD, value = (r.int("count") ?: 1).coerceIn(1, 366), unit = unitOf(r.str("per") ?: r.str("unit")).let { if (it == Repeat.UNIT_DAY) Repeat.UNIT_WEEK else it })
            "every_n", "repeat", "interval", "every" -> RepeatSpec(
                type = Repeat.EVERY_N, value = (r.int("every") ?: r.int("count") ?: 1).coerceIn(1, 365), unit = unitOf(r.str("unit")),
                flexible = r.bool("flexible") == true, startDay = r.int("startInDays")?.let { Dates.today() + it } ?: 0L
            )
            else -> null
        }
    }

    private fun priority(o: JsonObject): Int = when (o.str("priority")?.lowercase()) {
        "high", "urgent", "2", "3" -> 2
        "low", "0" -> 0
        else -> 1
    }

    private fun tagsOf(o: JsonObject): String {
        val list = o.arr("tags").mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.trimStart('#')?.takeIf { s -> s.isNotEmpty() } }
        return if (list.isNotEmpty()) list.joinToString(",") else (o.str("tags") ?: "").split(',').map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.joinToString(",")
    }

    private fun habit(o: JsonObject): HabitPlan? {
        val name = (o.str("name") ?: o.str("title"))?.take(60) ?: return null
        val icon = o.str("icon")?.lowercase()?.takeIf { it in IconKeys.all } ?: "check"
        val items = o.arr("items", "checklist", "subItems").mapNotNull { e ->
            ((e as? JsonPrimitive)?.contentOrNull ?: (e as? JsonObject)?.str("title"))?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
        }.take(20)
        var type = when (o.str("type")?.lowercase()?.replace(' ', '_')) {
            "numeric", "number", "value", "count", "amount" -> HabitType.NUMERIC
            "timer", "time", "duration" -> HabitType.TIMER
            "checklist", "list" -> HabitType.CHECKLIST
            else -> if (items.isNotEmpty()) HabitType.CHECKLIST else HabitType.YES_NO
        }
        if (type == HabitType.CHECKLIST && items.isEmpty()) type = HabitType.YES_NO
        val target = ((o.dbl("target") ?: o.dbl("targetMinutes") ?: o.dbl("goal") ?: 1.0)).coerceIn(0.1, 100000.0)
        val limit = o.bool("limit") == true || o.str("mode")?.lowercase() in setOf("at_most", "limit", "max")
        val repeat = parseRepeat(o)
        val mask = if (repeat?.type == Repeat.WEEKDAYS) repeat.daysMask else parseDays(o["days"])
        return HabitPlan(
            name, parseTime(o.str("time")), mask, icon, o.str("notes")?.take(300) ?: "",
            type, target, limit, (o.str("unit") ?: "").take(20), if (type == HabitType.CHECKLIST) items else emptyList(), repeat, o.bool("reminder")
        )
    }

    private fun subtask(e: JsonElement): SubtaskPlan? = when (e) {
        is JsonPrimitive -> e.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { SubtaskPlan(it.take(120), null) }
        is JsonObject -> (e.str("title") ?: e.str("name") ?: e.str("step"))?.take(120)
            ?.let { SubtaskPlan(it, (e.int("estimateMinutes") ?: e.int("minutes"))?.coerceIn(1, 600)) }
        else -> null
    }

    private fun task(o: JsonObject): TaskPlan? {
        val title = (o.str("title") ?: o.str("name"))?.take(120) ?: return null
        return TaskPlan(
            title, priority(o), o.int("dueInDays")?.coerceIn(0, 3650), o.int("estimateMinutes")?.coerceIn(1, 600),
            o.arr("subtasks", "steps").mapNotNull { subtask(it) }.take(12),
            o.str("notes")?.take(500) ?: "", parseTime(o.str("time")), tagsOf(o), o.bool("reminder")
        )
    }

    fun breakdown(raw: String): List<SubtaskPlan> {
        val o = asObject(extract(raw), "subtasks")
        val list = o.arr("subtasks", "steps", "tasks").mapNotNull { subtask(it) }.take(15)
        if (list.isEmpty()) throw AiParseException("The response contained no usable sub-tasks.")
        return list
    }

    private fun action(e: JsonElement): AiAction? {
        val o = e as? JsonObject ?: return null
        return when (o.str("op")?.lowercase()) {
            "create_habit" -> habit(o)?.let { CreateHabit(it) }
            "update_habit" -> {
                val id = o.long("id") ?: return null
                val t = o.str("time")
                val items = if (o.containsKey("items")) o.arr("items").mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }?.take(80) } else null
                UpdateHabit(
                    id, (o.str("name") ?: o.str("title"))?.take(60), parseTime(t),
                    clearTime = t != null && t.lowercase() in setOf("none", "null", "off", "no"),
                    daysMask = if (o.containsKey("days")) parseDays(o["days"]) else null,
                    icon = o.str("icon")?.lowercase()?.takeIf { it in IconKeys.all }, notes = o.str("notes")?.take(300),
                    target = o.dbl("target")?.coerceIn(0.1, 100000.0), unit = o.str("unit")?.take(20),
                    limit = o.bool("limit"), repeat = parseRepeat(o), items = items, reminder = o.bool("reminder")
                )
            }
            "delete_habit" -> o.long("id")?.let { DeleteHabit(it) }
            "create_task" -> task(o)?.let { CreateTask(it) }
            "update_task" -> {
                val id = o.long("id") ?: return null
                UpdateTask(
                    id, (o.str("title") ?: o.str("name"))?.take(120), if (o.containsKey("priority")) priority(o) else null,
                    o.int("dueInDays")?.coerceIn(0, 3650), clearDue = o.bool("clearDue") == true, done = o.bool("done"),
                    notes = o.str("notes")?.take(500), timeMinutes = parseTime(o.str("time")),
                    tags = if (o.containsKey("tags")) tagsOf(o) else null
                )
            }
            "delete_task" -> o.long("id")?.let { DeleteTask(it) }
            "create_pomodoro", "create_preset" -> CreatePreset(
                PomodoroPlan(o.str("label")?.take(40) ?: "Focus block", (o.int("focusMinutes") ?: 25).coerceIn(5, 120),
                    (o.int("breakMinutes") ?: 5).coerceIn(1, 60), (o.int("cycles") ?: 4).coerceIn(1, 12))
            )
            "create_journal", "add_journal" -> {
                val body = o.str("body") ?: o.str("text") ?: return null
                CreateJournal(JournalPlan((o.int("daysAgo") ?: 0).coerceIn(0, 36500), o.str("title")?.take(80) ?: "", body.take(4000), (o.int("mood") ?: 3).coerceIn(1, 5), tagsOf(o)))
            }
            else -> null
        }
    }

    private fun proposal(o: JsonObject): Proposal? {
        val actions = o.arr("actions").mapNotNull { action(it) }.take(30)
        if (actions.isEmpty()) return null
        return Proposal(o.str("summary")?.take(200) ?: "Proposed changes", actions)
    }

    fun proposalFromJson(text: String): Proposal? = runCatching { proposal(json.parseToJsonElement(text) as JsonObject) }.getOrNull()

    /** Never throws: anything that isn't our JSON shape is treated as a plain conversational reply. */
    fun chat(raw: String): ChatReply {
        val root = try { extract(raw) } catch (e: AiParseException) { return ChatReply(raw.trim(), null, false) }
        val o = root as? JsonObject ?: return ChatReply(raw.trim(), null, false)
        val reply = o.str("reply") ?: o.str("message") ?: o.str("text") ?: ""
        val prop = (o["proposal"] as? JsonObject)?.let { proposal(it) }
        val apply = o.bool("apply_pending") == true
        if (reply.isBlank() && prop == null && !apply) return ChatReply(raw.trim().take(4000), null, false)
        return ChatReply(reply, prop, apply)
    }

    // ---------------------------------------------------------------------------------------------
    // Encoding: proposals are stored in the chat as the same JSON the AI sends
    // ---------------------------------------------------------------------------------------------

    private fun timeStr(m: Int) = "%02d:%02d".format(m / 60, m % 60)
    private fun dayNames(mask: Int) = dayKeys.filterIndexed { i, _ -> (mask and (1 shl i)) != 0 }.map { it.uppercase() }
    private fun prioName(p: Int) = when (p) { 2 -> "HIGH"; 0 -> "LOW"; else -> "MEDIUM" }
    private fun unitName(u: Int) = when (u) { Repeat.UNIT_WEEK -> "week"; Repeat.UNIT_MONTH -> "month"; Repeat.UNIT_YEAR -> "year"; else -> "day" }
    private fun typeName(t: Int) = when (t) { HabitType.NUMERIC -> "numeric"; HabitType.TIMER -> "timer"; HabitType.CHECKLIST -> "checklist"; else -> "yes_no" }

    private fun encodeRepeat(r: RepeatSpec): JsonObject = buildJsonObject {
        when (r.type) {
            Repeat.WEEKDAYS -> { put("kind", "weekdays"); put("days", buildJsonArray { dayNames(r.daysMask).forEach { add(it) } }) }
            Repeat.MONTH_DAYS -> {
                put("kind", "month_days")
                put("monthDays", buildJsonArray {
                    (0..30).filter { (r.monthMask and (1L shl it)) != 0L }.forEach { add(it + 1) }
                    if ((r.monthMask and (1L shl Repeat.LAST_DAY_BIT)) != 0L) add("last")
                })
            }
            Repeat.YEAR_DAYS -> { put("kind", "year_days"); put("yearDays", buildJsonArray { r.yearDays.split(',').filter { it.isNotBlank() }.forEach { add(it) } }) }
            Repeat.PER_PERIOD -> { put("kind", "per_period"); put("count", r.value); put("per", unitName(r.unit)) }
            Repeat.EVERY_N -> { put("kind", "every_n"); put("every", r.value); put("unit", unitName(r.unit)); put("flexible", r.flexible) }
            else -> put("kind", "every_day")
        }
    }

    fun encode(p: Proposal): String = buildJsonObject {
        put("summary", p.summary)
        put("actions", buildJsonArray {
            p.actions.forEach { a ->
                add(buildJsonObject {
                    when (a) {
                        is CreateHabit -> {
                            val h = a.plan
                            put("op", "create_habit"); put("name", h.name); put("type", typeName(h.type))
                            if (h.type == HabitType.NUMERIC || h.type == HabitType.TIMER) { put("target", h.target); put("limit", h.limit) }
                            if (h.unit.isNotBlank()) put("unit", h.unit)
                            if (h.items.isNotEmpty()) put("items", buildJsonArray { h.items.forEach { add(it) } })
                            h.timeMinutes?.let { put("time", timeStr(it)) }
                            put("repeat", encodeRepeat(h.repeat ?: RepeatSpec(type = if (h.daysMask == 127) Repeat.EVERY_DAY else Repeat.WEEKDAYS, daysMask = h.daysMask)))
                            put("icon", h.icon); put("notes", h.notes)
                            h.reminder?.let { put("reminder", it) }
                        }
                        is UpdateHabit -> {
                            put("op", "update_habit"); put("id", a.id)
                            a.name?.let { put("name", it) }
                            if (a.clearTime) put("time", "none") else a.timeMinutes?.let { put("time", timeStr(it)) }
                            a.target?.let { put("target", it) }
                            a.unit?.let { put("unit", it) }
                            a.limit?.let { put("limit", it) }
                            a.items?.let { l -> put("items", buildJsonArray { l.forEach { add(it) } }) }
                            if (a.repeat != null) put("repeat", encodeRepeat(a.repeat))
                            else a.daysMask?.let { m -> put("days", buildJsonArray { dayNames(m).forEach { add(it) } }) }
                            a.icon?.let { put("icon", it) }; a.notes?.let { put("notes", it) }
                            a.reminder?.let { put("reminder", it) }
                        }
                        is DeleteHabit -> { put("op", "delete_habit"); put("id", a.id) }
                        is CreateTask -> {
                            val t = a.plan
                            put("op", "create_task"); put("title", t.title); put("priority", prioName(t.priority))
                            if (t.notes.isNotBlank()) put("notes", t.notes)
                            t.dueInDays?.let { put("dueInDays", it) }
                            t.timeMinutes?.let { put("time", timeStr(it)) }
                            t.estimateMinutes?.let { put("estimateMinutes", it) }
                            if (t.tags.isNotBlank()) put("tags", buildJsonArray { t.tags.split(',').forEach { add(it) } })
                            t.reminder?.let { put("reminder", it) }
                            put("subtasks", buildJsonArray {
                                t.subtasks.forEach { s -> add(buildJsonObject { put("title", s.title); s.estimateMinutes?.let { put("estimateMinutes", it) } }) }
                            })
                        }
                        is UpdateTask -> {
                            put("op", "update_task"); put("id", a.id)
                            a.title?.let { put("title", it) }
                            a.priority?.let { put("priority", prioName(it)) }
                            a.dueInDays?.let { put("dueInDays", it) }
                            a.timeMinutes?.let { put("time", timeStr(it)) }
                            a.tags?.let { tg -> put("tags", buildJsonArray { tg.split(',').filter { it.isNotBlank() }.forEach { add(it) } }) }
                            if (a.clearDue) put("clearDue", true)
                            a.done?.let { put("done", it) }; a.notes?.let { put("notes", it) }
                        }
                        is DeleteTask -> { put("op", "delete_task"); put("id", a.id) }
                        is CreatePreset -> {
                            put("op", "create_pomodoro"); put("label", a.plan.label)
                            put("focusMinutes", a.plan.focusMinutes); put("breakMinutes", a.plan.breakMinutes); put("cycles", a.plan.cycles)
                        }
                        is CreateJournal -> {
                            val j = a.plan
                            put("op", "create_journal"); put("daysAgo", j.daysAgo); put("title", j.title); put("body", j.body); put("mood", j.mood)
                            if (j.tags.isNotBlank()) put("tags", buildJsonArray { j.tags.split(',').forEach { add(it) } })
                        }
                    }
                })
            }
        })
    }.toString()
}
