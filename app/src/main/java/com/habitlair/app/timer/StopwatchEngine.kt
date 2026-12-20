package com.habitlair.app.timer

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.habitlair.app.data.Dates
import com.habitlair.app.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class StopwatchState(
    val habitId: Long? = null,
    val running: Boolean = false,
    val accumulatedMs: Long = 0L,
    val startedAt: Long = 0L
) {
    fun elapsedMs(now: Long = System.currentTimeMillis()): Long = accumulatedMs + if (running) (now - startedAt).coerceAtLeast(0L) else 0L
}

/**
 * The timer behind every timer-type habit. One habit runs at a time; pausing keeps the time, and "save" adds the
 * elapsed minutes to that habit's progress for today. State is stored on disk and a foreground service keeps the
 * process alive, so it keeps counting when the app is minimised.
 */
class StopwatchEngine(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val repo: Repository
) {
    private val prefs = ctx.getSharedPreferences("habit_stopwatch", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<StopwatchState> = _state.asStateFlow()

    private fun load(): StopwatchState {
        val id = prefs.getLong("habit", -1L)
        return if (id < 0) StopwatchState()
        else StopwatchState(id, prefs.getBoolean("running", false), prefs.getLong("acc", 0L), prefs.getLong("started", 0L))
    }

    private fun set(s: StopwatchState) {
        _state.value = s
        prefs.edit().putLong("habit", s.habitId ?: -1L).putBoolean("running", s.running)
            .putLong("acc", s.accumulatedMs).putLong("started", s.startedAt).apply()
    }

    private fun startService() {
        try { ContextCompat.startForegroundService(ctx, Intent(ctx, TimerService::class.java)) } catch (e: Exception) { /* not allowed right now */ }
    }

    /** Start, pause or resume the timer of [habitId]. Switching to another habit saves the previous one first. */
    fun toggle(habitId: Long) {
        val s = _state.value
        when {
            s.habitId == habitId && s.running -> pause()
            s.habitId == habitId -> resume()
            else -> { if (s.habitId != null) finish(); begin(habitId) }
        }
    }

    private fun begin(habitId: Long) {
        set(StopwatchState(habitId, true, 0L, System.currentTimeMillis()))
        startService()
    }

    fun resume() {
        val s = _state.value
        if (s.habitId == null || s.running) return
        set(s.copy(running = true, startedAt = System.currentTimeMillis()))
        startService()
    }

    fun pause() {
        val s = _state.value
        if (!s.running) return
        set(s.copy(running = false, accumulatedMs = s.elapsedMs(), startedAt = 0L))
    }

    /** Adds the elapsed time to today's progress of the habit and clears the timer. */
    fun finish() {
        val s = _state.value
        val id = s.habitId ?: return
        val ms = s.elapsedMs()
        set(StopwatchState())
        if (ms >= 1000) scope.launch { repo.addProgress(id, Dates.today(), ms / 60000.0) }
    }

    fun discard() { set(StopwatchState()) }
}
