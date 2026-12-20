package com.habitlair.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.habitlair.app.HabitLairApp
import com.habitlair.app.MainActivity
import com.habitlair.app.R
import com.habitlair.app.data.Dates
import com.habitlair.app.data.HabitType
import com.habitlair.app.data.isShownOn
import com.habitlair.app.data.progressLabel
import com.habitlair.app.data.step
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

const val ACTION_WIDGET_TAP = "com.habitlair.WIDGET_TAP"
const val EXTRA_KIND = "w_kind"
const val EXTRA_ID = "w_id"
const val EXTRA_HABIT = "w_habit"

const val KIND_HABIT = 0
const val KIND_TASK = 1
const val KIND_SUB = 2

/** One line of the widget: a habit, a task, or one item of a checklist habit. */
data class WidgetItem(
    val kind: Int, val id: Long, val habitId: Long, val title: String, val subtitle: String,
    val done: Boolean, val opensApp: Boolean = false
)

/**
 * Classic RemoteViews widgets (no Compose/Glance): every row has its own click intent that goes straight to
 * [WidgetClickReceiver], which changes the data and redraws all widgets.
 */
object WidgetRenderer {
    private class Palette(val bgRes: Int, val text: Int, val muted: Int, val accent: Int, val track: Int, val outline: Int)

    private fun palette(ctx: Context, style: Int): Palette = when (style) {
        1 -> Palette(R.drawable.widget_bg_midnight, 0xFFEAF2FF.toInt(), 0xFF9FB3CC.toInt(), 0xFF4DA3FF.toInt(), 0xFF22344D.toInt(), 0xFF6C84A3.toInt())
        2 -> Palette(R.drawable.widget_bg_sunrise, 0xFF3B2A1A.toInt(), 0xFF8A6D52.toInt(), 0xFFF2762E.toInt(), 0xFFFFD9B3.toInt(), 0xFFC9A27E.toInt())
        else -> Palette(
            R.drawable.widget_bg_dynamic, ctx.getColor(R.color.w_dyn_text), ctx.getColor(R.color.w_dyn_muted),
            ctx.getColor(R.color.w_dyn_accent), ctx.getColor(R.color.w_dyn_track), ctx.getColor(R.color.w_dyn_outline)
        )
    }

    suspend fun loadItems(context: Context): List<WidgetItem> {
        val c = (context.applicationContext as HabitLairApp).container
        val day = Dates.today()
        val completions = c.db.habits().allCompletions().groupBy { it.habitId }.mapValues { e -> e.value.map { it.epochDay }.toSet() }
        val progress = c.db.habits().allProgress().filter { it.epochDay == day }.associate { it.habitId to it.value }
        val subs = c.db.habits().allSubs().groupBy { it.habitId }
        val subDoneToday = c.db.habits().allSubDone().filter { it.epochDay == day }.map { it.subId }.toSet()
        val out = mutableListOf<WidgetItem>()
        c.db.habits().all()
            .filter { h -> !h.archived && h.isShownOn(day, completions[h.id] ?: emptySet()) }
            .sortedWith(compareBy({ it.sortOrder }, { it.id }))
            .forEach { h ->
                val time = if (h.timeMinutes != null) " · " + Dates.fmtTime(h.timeMinutes) else ""
                val list = subs[h.id].orEmpty()
                val sub = when (h.type) {
                    HabitType.NUMERIC, HabitType.TIMER -> h.progressLabel(progress[h.id] ?: 0.0) + time
                    HabitType.CHECKLIST -> "Checklist " + list.count { it.id in subDoneToday } + "/" + list.size + time
                    else -> "Habit$time"
                }
                val done = day in (completions[h.id] ?: emptySet())
                out += WidgetItem(KIND_HABIT, h.id, h.id, h.name, sub, done, opensApp = h.type == HabitType.TIMER)
                if (h.type == HabitType.CHECKLIST) list.forEach { s -> out += WidgetItem(KIND_SUB, s.id, h.id, s.title, "", s.id in subDoneToday) }
            }
        c.db.tasks().all()
            .filter { it.parentId == null && it.dueEpochDay != null && (it.dueEpochDay == day || (it.dueEpochDay < day && !it.done)) }
            .sortedBy { it.sortOrder }
            .forEach { t ->
                val sub = if (t.dueEpochDay != null && t.dueEpochDay < day) "Task · overdue" else "Task · due today"
                out += WidgetItem(KIND_TASK, t.id, 0L, t.title, sub, t.done)
            }
        return out
    }

    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun progressBitmap(ctx: Context, widthDp: Int, fraction: Float, track: Int, fill: Int): Bitmap {
        val w = dp(ctx, widthDp.coerceIn(80, 360))
        val h = dp(ctx, 8).coerceAtLeast(6)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = h / 2f
        paint.color = track
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, paint)
        if (fraction > 0f) {
            paint.color = fill
            canvas.drawRoundRect(RectF(0f, 0f, (w * fraction.coerceIn(0f, 1f)).coerceAtLeast(h.toFloat()), h.toFloat()), r, r, paint)
        }
        return bmp
    }

    private fun tapIntent(ctx: Context, item: WidgetItem): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (item.opensApp) {
            val i = Intent(ctx, MainActivity::class.java).setData(Uri.parse("habitlair://open/${item.id}"))
            PendingIntent.getActivity(ctx, 1, i, flags)
        } else {
            val i = Intent(ctx, WidgetClickReceiver::class.java)
                .setAction(ACTION_WIDGET_TAP)
                .setData(Uri.parse("habitlair://widget/${item.kind}/${item.id}"))
                .putExtra(EXTRA_KIND, item.kind).putExtra(EXTRA_ID, item.id).putExtra(EXTRA_HABIT, item.habitId)
            PendingIntent.getBroadcast(ctx, 0, i, flags)
        }
    }

    private fun build(ctx: Context, style: Int, options: Bundle?, items: List<WidgetItem>, dateText: String): RemoteViews {
        val p = palette(ctx, style)
        val widthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250) ?: 250
        val heightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 250) ?: 250
        val compact = widthDp < 170
        val headerH = if (compact) 56 else 84
        val rowH = if (compact) 40 else 50
        val maxRows = ((heightDp - headerH) / rowH).coerceAtLeast(1)
        val shown = if (items.size > maxRows) items.take((maxRows - 1).coerceAtLeast(1)) else items
        val hidden = items.size - shown.size
        val topLevel = items.filter { it.kind != KIND_SUB }
        val done = topLevel.count { it.done }
        val total = topLevel.size

        val rv = RemoteViews(ctx.packageName, R.layout.widget_root)
        rv.setInt(R.id.w_root, "setBackgroundResource", p.bgRes)
        rv.setTextColor(R.id.w_title, p.text)
        rv.setTextColor(R.id.w_date, p.muted)
        rv.setTextColor(R.id.w_count, p.accent)
        rv.setTextColor(R.id.w_empty, p.muted)
        rv.setTextColor(R.id.w_more, p.muted)
        rv.setTextViewText(R.id.w_date, dateText)
        rv.setViewVisibility(R.id.w_date, if (compact) View.GONE else View.VISIBLE)
        rv.setTextViewTextSize(R.id.w_title, TypedValue.COMPLEX_UNIT_SP, if (compact) 16f else 20f)
        rv.setTextViewText(R.id.w_title, if (total > 0 && done == total) "All done 🎉" else "Today")
        rv.setTextViewText(R.id.w_count, "$done/$total")
        rv.setImageViewBitmap(R.id.w_progress, progressBitmap(ctx, widthDp - 28, if (total == 0) 0f else done.toFloat() / total, p.track, p.accent))
        val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        rv.setOnClickPendingIntent(R.id.w_header, open)

        rv.removeAllViews(R.id.w_rows)
        rv.setViewVisibility(R.id.w_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
        shown.forEach { item ->
            val row = RemoteViews(ctx.packageName, R.layout.widget_row)
            val sub = item.kind == KIND_SUB
            val title = SpannableString(item.title)
            if (item.done) title.setSpan(StrikethroughSpan(), 0, title.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            row.setTextViewText(R.id.r_title, title)
            row.setTextColor(R.id.r_title, if (item.done) p.muted else p.text)
            row.setTextViewTextSize(R.id.r_title, TypedValue.COMPLEX_UNIT_SP, if (compact || sub) 13f else 15f)
            row.setTextViewText(R.id.r_sub, item.subtitle)
            row.setTextColor(R.id.r_sub, p.muted)
            row.setViewVisibility(R.id.r_sub, if (!compact && item.subtitle.isNotEmpty()) View.VISIBLE else View.GONE)
            row.setImageViewResource(R.id.r_check, if (item.done) R.drawable.ic_check_on else R.drawable.ic_check_off)
            row.setInt(R.id.r_check, "setColorFilter", if (item.done) p.accent else p.outline)
            row.setInt(R.id.r_root, "setBackgroundResource", R.drawable.widget_row_ripple)
            row.setViewPadding(R.id.r_root, if (sub) dp(ctx, 14) else 0, dp(ctx, if (compact) 5 else 6), 0, dp(ctx, if (compact) 5 else 6))
            // the whole row is the tap target
            row.setOnClickPendingIntent(R.id.r_root, tapIntent(ctx, item))
            rv.addView(R.id.w_rows, row)
        }
        if (hidden > 0) {
            rv.setViewVisibility(R.id.w_more, View.VISIBLE)
            rv.setTextViewText(R.id.w_more, "+$hidden more · open the app")
            rv.setOnClickPendingIntent(R.id.w_more, open)
        } else rv.setViewVisibility(R.id.w_more, View.GONE)
        return rv
    }

    private val providers = listOf(
        0 to DynamicWidgetReceiver::class.java,
        1 to MidnightWidgetReceiver::class.java,
        2 to SunriseWidgetReceiver::class.java
    )

    /** Redraws the given widget instances of one colour scheme. */
    suspend fun update(ctx: Context, style: Int, ids: IntArray, preloaded: List<WidgetItem>? = null) {
        if (ids.isEmpty()) return
        val mgr = AppWidgetManager.getInstance(ctx)
        val items = preloaded ?: loadItems(ctx)
        val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
        for (id in ids) {
            try { mgr.updateAppWidget(id, build(ctx, style, mgr.getAppWidgetOptions(id), items, date)) } catch (e: Exception) { /* widget removed meanwhile */ }
        }
    }

    suspend fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val placed = providers.map { (style, cls) -> style to mgr.getAppWidgetIds(ComponentName(ctx, cls)) }.filter { it.second.isNotEmpty() }
        if (placed.isEmpty()) return
        val items = loadItems(ctx)
        placed.forEach { (style, ids) -> update(ctx, style, ids, items) }
    }
}

/** Redraws every placed widget (called whenever habits, tasks or progress change). */
suspend fun updateAllWidgets(ctx: Context) {
    try { WidgetRenderer.updateAll(ctx) } catch (e: Exception) { /* nothing to update */ }
}

abstract class BaseWidgetProvider(private val style: Int) : AppWidgetProvider() {
    private fun refresh(context: Context, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext as HabitLairApp
        app.container.scope.launch {
            try { WidgetRenderer.update(context.applicationContext, style, ids) } finally { pending.finish() }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = refresh(context, appWidgetIds)

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        refresh(context, intArrayOf(appWidgetId))
}

class DynamicWidgetReceiver : BaseWidgetProvider(0)
class MidnightWidgetReceiver : BaseWidgetProvider(1)
class SunriseWidgetReceiver : BaseWidgetProvider(2)

/** Handles a tap on a widget row: ticks a habit, a checklist item or a task, then redraws every widget. */
class WidgetClickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_WIDGET_TAP) return
        val kind = intent.getIntExtra(EXTRA_KIND, -1)
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        val habitId = intent.getLongExtra(EXTRA_HABIT, 0L)
        if (kind < 0 || id < 0) return
        val pending = goAsync()
        val c = (context.applicationContext as HabitLairApp).container
        c.scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val today = Dates.today()
                    when (kind) {
                        KIND_TASK -> {
                            val t = c.db.tasks().get(id)
                            if (t != null) c.repo.setTaskDone(id, !t.done)
                        }
                        KIND_SUB -> c.repo.toggleSub(id, habitId, today)
                        else -> {
                            val h = c.db.habits().get(id)
                            if (h != null) {
                                when (h.type) {
                                    HabitType.NUMERIC -> c.repo.addProgress(id, today, h.step)
                                    HabitType.YES_NO -> c.repo.toggleHabit(id, today)
                                    else -> { /* timers open the app */ }
                                }
                            }
                        }
                    }
                }
                updateAllWidgets(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
