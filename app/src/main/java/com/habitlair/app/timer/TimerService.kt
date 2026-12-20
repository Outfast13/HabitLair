package com.habitlair.app.timer

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.habitlair.app.HabitLairApp
import com.habitlair.app.MainActivity
import com.habitlair.app.R
import com.habitlair.app.work.Notifier
import com.habitlair.app.work.TIMER_CHANNEL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the Pomodoro and habit timers alive while the app is minimised.
 * It shows a live notification (the system draws the ticking time) with pause and save buttons,
 * and stops itself as soon as nothing is running.
 */
class TimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val c = (application as HabitLairApp).container
        when (intent?.action) {
            ACTION_TOGGLE_STOPWATCH -> if (c.stopwatch.state.value.running) c.stopwatch.pause() else c.stopwatch.resume()
            ACTION_SAVE_STOPWATCH -> c.stopwatch.finish()
            ACTION_TOGGLE_POMODORO -> if (c.pomodoro.state.value.running) c.pomodoro.pause() else c.pomodoro.start()
        }
        Notifier.ensureChannels(this)
        goForeground(build(null, c.pomodoro.state.value, c.stopwatch.state.value))
        if (job == null) {
            job = scope.launch {
                combine(c.pomodoro.state, c.stopwatch.state) { p, s -> p to s }.collect { (p, s) ->
                    if (!p.running && !s.running) {
                        ServiceCompat.stopForeground(this@TimerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        val name = s.habitId?.let { c.db.habits().get(it)?.name }
                        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build(name, p, s))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) ServiceCompat.startForeground(this, NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, n)
    }

    private fun action(act: String, code: Int): PendingIntent =
        PendingIntent.getService(this, code, Intent(this, TimerService::class.java).setAction(act), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun build(habitName: String?, p: TimerState, s: StopwatchState): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(this, TIMER_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(open)
        if (s.running && !p.running) {
            b.setContentTitle(habitName ?: "Habit timer").setContentText("Timer running")
                .setUsesChronometer(true).setWhen(System.currentTimeMillis() - s.elapsedMs())
                .addAction(0, "Pause", action(ACTION_TOGGLE_STOPWATCH, 1))
                .addAction(0, "Save time", action(ACTION_SAVE_STOPWATCH, 2))
        } else if (p.running && !s.running) {
            b.setContentTitle(p.phase.label).setContentText("Pomodoro")
                .setUsesChronometer(true).setChronometerCountDown(true).setWhen(p.endAtMs)
                .addAction(0, "Pause", action(ACTION_TOGGLE_POMODORO, 3))
        } else if (p.running && s.running) {
            b.setContentTitle("Two timers running")
                .setContentText((habitName ?: "Habit") + " · " + p.phase.label)
                .addAction(0, "Pause habit", action(ACTION_TOGGLE_STOPWATCH, 1))
                .addAction(0, "Pause Pomodoro", action(ACTION_TOGGLE_POMODORO, 3))
        } else {
            b.setContentTitle("Starting timer…")
        }
        return b.build()
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIF_ID = 7100
        const val ACTION_TOGGLE_STOPWATCH = "com.habitlair.TIMER_TOGGLE_STOPWATCH"
        const val ACTION_SAVE_STOPWATCH = "com.habitlair.TIMER_SAVE_STOPWATCH"
        const val ACTION_TOGGLE_POMODORO = "com.habitlair.TIMER_TOGGLE_POMODORO"
    }
}
