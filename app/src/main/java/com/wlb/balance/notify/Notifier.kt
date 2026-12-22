package com.wlb.balance.notify

import com.wlb.balance.data.tr
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.wlb.balance.MainActivity
import com.wlb.balance.R
import com.wlb.balance.data.BalanceCalculator
import com.wlb.balance.data.Repository

/**
 * Status notification while you work (with Break / Resume / Stop buttons),
 * plus inexact alarms for "take a break" and "daily goal reached" nudges.
 */
object Notifier {
    private const val CHANNEL_STATUS = "status"
    private const val CHANNEL_NUDGE = "nudges"
    private const val ID_STATUS = 1
    private const val ID_NUDGE = 2

    const val ACTION_BREAK = "com.wlb.balance.BREAK"
    const val ACTION_RESUME = "com.wlb.balance.RESUME"
    const val ACTION_STOP = "com.wlb.balance.STOP"
    const val ACTION_BREAK_REMINDER = "com.wlb.balance.BREAK_REMINDER"
    const val ACTION_GOAL_REACHED = "com.wlb.balance.GOAL_REACHED"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_STATUS, tr("Work timer", "שעון עבודה"), NotificationManager.IMPORTANCE_LOW)
                .apply { description = tr("Shows the running work timer", "מציג את שעון העבודה הפעיל") }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_NUDGE, tr("Balance reminders", "תזכורות"), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = tr("Break reminders and end-of-day nudges", "תזכורות להפסקה ולסיום יום") }
        )
    }

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

    /** Bring the status notification and alarms in line with the current state. */
    fun sync(context: Context) {
        val data = Repository.get(context).current
        val active = data.active
        val nm = NotificationManagerCompat.from(context)
        cancelAlarms(context)
        if (active == null || !data.settings.notificationsEnabled || !canNotify(context)) {
            nm.cancel(ID_STATUS)
            return
        }
        val now = System.currentTimeMillis()
        val builder = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(context))
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
        if (active.onBreak) {
            builder.setContentTitle(tr("On a break", "בהפסקה"))
                .setContentText(tr("Worked ", "עבדתם ") + BalanceCalculator.formatMinutes((active.workedMillis(now) / 60_000).toInt()) + tr(" so far", " עד כה"))
                .setUsesChronometer(true)
                .setWhen(active.breakStart!!)
                .addAction(0, tr("Resume", "חזרה לעבודה"), action(context, ACTION_RESUME))
                .addAction(0, tr("Stop", "סיום"), action(context, ACTION_STOP))
        } else {
            builder.setContentTitle(tr("Working", "בעבודה"))
                .setContentText(tr("Tap to open your balance dashboard", "לחצו לפתיחת האפליקציה"))
                .setUsesChronometer(true)
                .setWhen(now - active.workedMillis(now))
                .addAction(0, tr("Take a break", "יציאה להפסקה"), action(context, ACTION_BREAK))
                .addAction(0, tr("Stop", "סיום"), action(context, ACTION_STOP))
            scheduleAlarms(context)
        }
        try {
            nm.notify(ID_STATUS, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun nudge(context: Context, title: String, text: String) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_NUDGE)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .addAction(0, tr("Take a break", "יציאה להפסקה"), action(context, ACTION_BREAK))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID_NUDGE, n)
        } catch (_: SecurityException) {
        }
    }

    private fun scheduleAlarms(context: Context) {
        val data = Repository.get(context).current
        val active = data.active ?: return
        val am = context.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val every = data.settings.breakEveryMinutes
        if (every > 0) {
            var at = active.focusSince + every * 60_000L
            while (at <= now) at += every * 60_000L // next reminder, once per interval
            am.set(AlarmManager.RTC_WAKEUP, at, alarm(context, ACTION_BREAK_REMINDER))
        }
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val doneToday = BalanceCalculator.dayStats(today, data.sessions, data.settings, zone).workedMinutes * 60_000L
        val remaining = data.settings.dailyGoalMinutes * 60_000L - doneToday - active.workedMillis(now)
        if (remaining > 0) {
            am.set(AlarmManager.RTC_WAKEUP, now + remaining, alarm(context, ACTION_GOAL_REACHED))
        }
    }

    private fun cancelAlarms(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(alarm(context, ACTION_BREAK_REMINDER))
        am.cancel(alarm(context, ACTION_GOAL_REACHED))
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(context: Context, act: String): PendingIntent = PendingIntent.getBroadcast(
        context, act.hashCode(),
        Intent(context, ActionReceiver::class.java).setAction(act),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun alarm(context: Context, act: String) = action(context, act)
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = Repository.get(context)
        val data = repo.current
        val active = data.active
        when (intent.action) {
            Notifier.ACTION_BREAK -> {
                repo.startBreak()
                NotificationManagerCompat.from(context).cancel(2)
            }
            Notifier.ACTION_RESUME -> repo.endBreak()
            Notifier.ACTION_STOP -> repo.stopWork()
            Notifier.ACTION_BREAK_REMINDER -> if (active != null && !active.onBreak) {
                val mins = ((System.currentTimeMillis() - active.focusSince) / 60_000).toInt()
                Notifier.nudge(
                    context, tr("Time for a break", "זמן להפסקה"),
                    tr("You've been focused for ${BalanceCalculator.formatMinutes(mins)}. Stand up, stretch, drink some water.", "אתם עובדים ברצף ${BalanceCalculator.formatMinutes(mins)}. כדאי לקום, להתמתח ולשתות מים."),
                )
            }
            Notifier.ACTION_GOAL_REACHED -> if (active != null) {
                Notifier.nudge(
                    context, tr("Daily goal reached", "הגעתם ליעד היומי"),
                    tr("You've hit your ${BalanceCalculator.formatMinutes(data.settings.dailyGoalMinutes)} goal for today. Time to wrap up and switch off.", "השלמתם את היעד היומי של ${BalanceCalculator.formatMinutes(data.settings.dailyGoalMinutes)}. אפשר לסיים ולהתנתק."),
                )
            }
        }
        Notifier.sync(context)
    }
}
