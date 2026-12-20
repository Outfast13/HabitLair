package com.habitlair.app.ai

import androidx.room.withTransaction
import com.habitlair.app.data.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

sealed interface AiAction
data class CreateHabit(val plan: HabitPlan) : AiAction
data class UpdateHabit(
    val id: Long, val name: String?, val timeMinutes: Int?, val clearTime: Boolean,
    val daysMask: Int?, val icon: String?, val notes: String?,
    val target: Double? = null, val unit: String? = null, val limit: Boolean? = null,
    val repeat: RepeatSpec? = null, val items: List<String>? = null, val reminder: Boolean? = null
) : AiAction
data class DeleteHabit(val id: Long) : AiAction
data class CreateTask(val plan: TaskPlan) : AiAction
data class UpdateTask(
    val id: Long, val title: String?, val priority: Int?, val dueInDays: Int?, val clearDue: Boolean,
    val done: Boolean?, val notes: String?, val timeMinutes: Int? = null, val tags: String? = null
) : AiAction
data class DeleteTask(val id: Long) : AiAction
data class CreatePreset(val plan: PomodoroPlan) : AiAction
data class CreateJournal(val plan: JournalPlan) : AiAction

data class Proposal(val summary: String, val actions: List<AiAction>)
data class ChatReply(val reply: String, val proposal: Proposal?, val applyPending: Boolean)

private fun habitKind(t: Int) = when (t) { HabitType.NUMERIC -> "numeric"; HabitType.TIMER -> "timer"; HabitType.CHECKLIST -> "checklist"; else -> "yes/no" }

fun AiAction.describe(habits: Map<Long, String>, tasks: Map<Long, String>): String = when (this) {
    is CreateHabit -> {
        val h = plan
        val rep = (h.repeat ?: repeatForMask(h.daysMask)).let { Habit(name = "", repeatType = it.type).withRepeat(it).repeatSummary() }
        val goal = when (h.type) {
            HabitType.NUMERIC -> " · " + (if (h.limit) "max " else "") + fmtNum(h.target) + (if (h.unit.isBlank()) "" else " ${h.unit}")
            HabitType.TIMER -> " · " + (if (h.limit) "max " else "") + fmtNum(h.target) + " min"
            HabitType.CHECKLIST -> " · " + h.items.size + " items: " + h.items.joinToString(", ").take(80)
            else -> ""
        }
        "New ${habitKind(h.type)} habit: ${h.name}$goal · $rep${h.timeMinutes?.let { " at " + Dates.fmtTime(it) } ?: ""}"
    }
    is UpdateHabit -> "Change habit \"${habits[id] ?: "#$id"}\":" + listOfNotNull(
        name?.let { " rename to $it" }, if (clearTime) " remove time" else timeMinutes?.let { " time ${Dates.fmtTime(it)}" },
        daysMask?.let { " days ${Dates.daysLabel(it)}" }, repeat?.let { r -> " repeat: " + Habit(name = "").withRepeat(r).repeatSummary() },
        target?.let { " goal ${fmtNum(it)}" }, unit?.let { " unit $it" }, limit?.let { if (it) " as a limit" else " as a goal" },
        items?.let { " checklist (${it.size} items)" }, icon?.let { " icon $it" }, notes?.let { " notes" }
    ).joinToString(",")
    is DeleteHabit -> "Delete habit \"${habits[id] ?: "#$id"}\" and its history"
    is CreateTask -> "New task: ${plan.title}" + (plan.dueInDays?.let { " · due in $it d" } ?: "") + (plan.timeMinutes?.let { " at " + Dates.fmtTime(it) } ?: "") +
        if (plan.subtasks.isNotEmpty()) " (${plan.subtasks.size} sub-tasks)" else ""
    is UpdateTask -> "Change task \"${tasks[id] ?: "#$id"}\":" + listOfNotNull(
        title?.let { " rename to $it" }, priority?.let { " priority ${listOf("low", "medium", "high")[it.coerceIn(0, 2)]}" },
        dueInDays?.let { " due in $it d" }, timeMinutes?.let { " at ${Dates.fmtTime(it)}" }, tags?.let { " tags" },
        if (clearDue) " remove due date" else null, done?.let { if (it) " mark done" else " reopen" }, notes?.let { " notes" }
    ).joinToString(",")
    is DeleteTask -> "Delete task \"${tasks[id] ?: "#$id"}\""
    is CreatePreset -> "New Pomodoro preset: ${plan.label} (${plan.focusMinutes}/${plan.breakMinutes} × ${plan.cycles})"
    is CreateJournal -> "New journal entry (${plan.daysAgo} d ago): " + (plan.title.ifBlank { plan.body }).take(60)
}

@Serializable
sealed interface Inverse

@Serializable @SerialName("delete_habit")
data class InvDeleteHabit(val id: Long) : Inverse

@Serializable @SerialName("restore_habit")
data class InvRestoreHabit(
    val habit: Habit, val completions: List<HabitCompletion> = emptyList(),
    val subs: List<HabitSub> = emptyList(), val restoreSubs: Boolean = false
) : Inverse

@Serializable @SerialName("delete_task")
data class InvDeleteTask(val id: Long) : Inverse

@Serializable @SerialName("restore_task")
data class InvRestoreTask(val task: TaskItem, val subs: List<TaskItem> = emptyList()) : Inverse

@Serializable @SerialName("delete_preset")
data class InvDeletePreset(val id: Long) : Inverse

@Serializable @SerialName("delete_journal")
data class InvDeleteJournal(val id: Long) : Inverse

data class ApplyResult(val changeId: Long?, val applied: Int, val skipped: List<String>)

/** Applies confirmed proposals and records exactly what is needed to undo them. */
class AiApplier(private val repo: Repository) {
    private val db = repo.db
    private val scheduler = repo.scheduler
    private val json = Json { classDiscriminator = "op"; ignoreUnknownKeys = true; encodeDefaults = true }
    private val colors = listOf(0xFF7CB342, 0xFF9C6FE4, 0xFFD63DAA, 0xFF2FA37F, 0xFF3F8CF2, 0xFFF2A33A, 0xFFE0415F, 0xFF26A6C9)

    suspend fun apply(p: Proposal, selected: Set<Int>): ApplyResult {
        val inverses = mutableListOf<Inverse>()
        val skipped = mutableListOf<String>()
        val habitsTouched = mutableSetOf<Long>()
        val tasksTouched = mutableSetOf<Long>()
        val removedHabits = mutableSetOf<Long>()
        val removedTasks = mutableSetOf<Long>()
        var applied = 0
        val today = Dates.today()

        db.withTransaction {
            p.actions.forEachIndexed { idx, a ->
                if (idx !in selected) return@forEachIndexed
                when (a) {
                    is CreateHabit -> {
                        val pl = a.plan
                        val order = db.placeHabitOrder(pl.timeMinutes)
                        val base = Habit(
                            name = pl.name, icon = pl.icon, colorHex = colors[order.coerceAtLeast(0) % colors.size], timeMinutes = pl.timeMinutes,
                            notes = pl.notes, type = pl.type, target = pl.target, limitMode = if (pl.limit) 1 else 0, unit = pl.unit,
                            reminder = pl.reminder ?: true, sortOrder = order
                        )
                        val id = db.habits().upsert(base.withRepeat(pl.repeat ?: repeatForMask(pl.daysMask)))
                        pl.items.forEachIndexed { i, t -> db.habits().upsertSub(HabitSub(habitId = id, title = t, sortOrder = i)) }
                        inverses += InvDeleteHabit(id); habitsTouched += id; applied++
                    }
                    is UpdateHabit -> {
                        val h = db.habits().get(a.id)
                        if (h == null) skipped += "Habit #${a.id} no longer exists" else {
                            val replaceItems = a.items != null && h.type == HabitType.CHECKLIST && a.items.isNotEmpty()
                            inverses += InvRestoreHabit(h, emptyList(), if (replaceItems) db.habits().subsOf(h.id) else emptyList(), replaceItems)
                            val numeric = h.type == HabitType.NUMERIC || h.type == HabitType.TIMER
                            var nh = h.copy(
                                name = a.name ?: h.name, timeMinutes = if (a.clearTime) null else (a.timeMinutes ?: h.timeMinutes),
                                icon = a.icon ?: h.icon, notes = a.notes ?: h.notes, reminder = a.reminder ?: h.reminder,
                                target = if (numeric) (a.target ?: h.target) else h.target,
                                unit = if (h.type == HabitType.NUMERIC) (a.unit ?: h.unit) else h.unit,
                                limitMode = if (numeric) (a.limit?.let { if (it) 1 else 0 } ?: h.limitMode) else h.limitMode
                            )
                            val rep = a.repeat ?: a.daysMask?.let { repeatForMask(it) }
                            if (rep != null) nh = nh.withRepeat(rep)
                            db.habits().upsert(nh)
                            if (replaceItems) {
                                db.habits().subsOf(h.id).forEach { db.habits().deleteSubDoneOfSub(it.id); db.habits().deleteSub(it.id) }
                                a.items?.forEachIndexed { i, t -> db.habits().upsertSub(HabitSub(habitId = h.id, title = t, sortOrder = i)) }
                            }
                            habitsTouched += a.id; applied++
                        }
                    }
                    is DeleteHabit -> {
                        val h = db.habits().get(a.id)
                        if (h == null) skipped += "Habit #${a.id} no longer exists" else {
                            inverses += InvRestoreHabit(h, db.habits().allCompletions().filter { it.habitId == a.id })
                            db.tasks().unlinkHabit(a.id); db.habits().delete(a.id)
                            removedHabits += a.id; applied++
                        }
                    }
                    is CreateTask -> {
                        val pl = a.plan
                        val order = (db.tasks().maxTopOrder() ?: -1) + 1
                        val due = pl.dueInDays?.let { today + it } ?: if (pl.timeMinutes != null) today else null
                        val id = db.tasks().upsert(TaskItem(
                            title = pl.title, notes = pl.notes, priority = pl.priority, estimateMinutes = pl.estimateMinutes,
                            dueEpochDay = due, dueMinutes = if (due != null) pl.timeMinutes else null, tags = pl.tags,
                            reminder = pl.reminder ?: true, sortOrder = order
                        ))
                        pl.subtasks.forEachIndexed { i, s -> db.tasks().upsert(TaskItem(title = s.title, estimateMinutes = s.estimateMinutes, parentId = id, sortOrder = i)) }
                        inverses += InvDeleteTask(id); tasksTouched += id; applied++
                    }
                    is UpdateTask -> {
                        val t = db.tasks().get(a.id)
                        if (t == null) skipped += "Task #${a.id} no longer exists" else {
                            inverses += InvRestoreTask(t)
                            val due = if (a.clearDue) null else (a.dueInDays?.let { today + it } ?: t.dueEpochDay)
                            db.tasks().upsert(t.copy(
                                title = a.title ?: t.title, priority = a.priority ?: t.priority, notes = a.notes ?: t.notes,
                                dueEpochDay = due, dueMinutes = if (due == null) null else (a.timeMinutes ?: t.dueMinutes), tags = a.tags ?: t.tags,
                                done = a.done ?: t.done, doneAt = if (a.done == true) System.currentTimeMillis() else if (a.done == false) null else t.doneAt))
                            tasksTouched += a.id; applied++
                        }
                    }
                    is DeleteTask -> {
                        val t = db.tasks().get(a.id)
                        if (t == null) skipped += "Task #${a.id} no longer exists" else {
                            inverses += InvRestoreTask(t, db.tasks().children(a.id))
                            db.tasks().deleteChildren(a.id); db.tasks().delete(a.id)
                            removedTasks += a.id; applied++
                        }
                    }
                    is CreatePreset -> {
                        val id = db.pomodoro().upsertPreset(PomodoroPreset(label = a.plan.label, focusMin = a.plan.focusMinutes, breakMin = a.plan.breakMinutes, cycles = a.plan.cycles))
                        inverses += InvDeletePreset(id); applied++
                    }
                    is CreateJournal -> {
                        val j = a.plan
                        val id = db.journal().upsert(JournalEntry(epochDay = today - j.daysAgo, title = j.title, body = j.body, mood = j.mood, tags = j.tags))
                        inverses += InvDeleteJournal(id); applied++
                    }
                }
            }
        }
        removedHabits.forEach { scheduler.cancel(Owner.HABIT, it) }
        removedTasks.forEach { scheduler.cancel(Owner.TASK, it) }
        habitsTouched.forEach { scheduler.syncHabit(it) }
        tasksTouched.forEach { scheduler.syncTask(it) }
        repo.refreshWidget()
        if (applied == 0) return ApplyResult(null, 0, skipped)
        val change = db.aiChanges().insert(AiChange(summary = p.summary, inverseJson = json.encodeToString(ListSerializer(Inverse.serializer()), inverses)))
        return ApplyResult(change, applied, skipped)
    }

    /** Restores the exact before-state of everything the change touched. */
    suspend fun undo(changeId: Long): Boolean {
        val ch = db.aiChanges().get(changeId) ?: return false
        if (ch.undone) return false
        val list = json.decodeFromString(ListSerializer(Inverse.serializer()), ch.inverseJson)
        db.withTransaction {
            list.asReversed().forEach { inv ->
                when (inv) {
                    is InvDeleteHabit -> {
                        scheduler.cancel(Owner.HABIT, inv.id)
                        db.habits().subsOf(inv.id).forEach { db.habits().deleteSubDoneOfSub(it.id) }
                        db.habits().deleteSubsOf(inv.id)
                        db.habits().deleteProgressOf(inv.id)
                        db.habits().delete(inv.id)
                    }
                    is InvRestoreHabit -> {
                        db.habits().upsert(inv.habit)
                        db.habits().insertCompletions(inv.completions)
                        if (inv.restoreSubs) {
                            db.habits().subsOf(inv.habit.id).forEach { db.habits().deleteSubDoneOfSub(it.id); db.habits().deleteSub(it.id) }
                            inv.subs.forEach { db.habits().upsertSub(it) }
                        }
                    }
                    is InvDeleteTask -> { scheduler.cancel(Owner.TASK, inv.id); db.tasks().deleteChildren(inv.id); db.tasks().delete(inv.id) }
                    is InvRestoreTask -> { db.tasks().upsert(inv.task); inv.subs.forEach { db.tasks().upsert(it) } }
                    is InvDeletePreset -> db.pomodoro().deletePreset(inv.id)
                    is InvDeleteJournal -> db.journal().delete(inv.id)
                }
            }
            db.aiChanges().markUndone(changeId)
            db.chat().markUndone(changeId)
        }
        scheduler.rescheduleAll()
        repo.refreshWidget()
        return true
    }
}
