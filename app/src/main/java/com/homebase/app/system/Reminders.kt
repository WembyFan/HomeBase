package com.homebase.app.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.homebase.app.data.HomeStore
import com.homebase.app.data.collectedOn
import com.homebase.app.data.morningLines
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Two daily alarms: the morning summary (bills, renewals, trials, chores) and the evening bin reminder.
 * They use inexact alarms (within about 10 minutes), which need no special permission.
 */
object Reminders {
    const val ACTION_MORNING = "com.homebase.app.MORNING"
    const val ACTION_BINS = "com.homebase.app.BINS"

    fun scheduleAll(context: Context) {
        HomeStore.init(context)
        val s = HomeStore.current.settings
        schedule(context, ACTION_MORNING, s.morningAt)
        schedule(context, ACTION_BINS, s.binsAt)
    }

    private fun schedule(context: Context, action: String, minutes: Int) {
        val am = context.getSystemService(AlarmManager::class.java)
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atStartOfDay().plusMinutes(minutes.toLong())
        if (!at.isAfter(now)) at = at.plusDays(1)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setWindow(AlarmManager.RTC_WAKEUP, millis, 10 * 60 * 1000L, pending(context, action))
    }

    private fun pending(context: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, action.hashCode(),
            Intent(context, ReminderReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HomeStore.init(context)
        val today = LocalDate.now()
        when (intent.action) {
            Reminders.ACTION_MORNING -> {
                HomeStore.rollForward(today)
                Notify.morning(context, HomeStore.current.morningLines(today))
                HomeWidget.refresh(context)
            }
            Reminders.ACTION_BINS -> {
                val bins = HomeStore.current.bins.collectedOn(today.plusDays(1))
                Notify.bins(context, bins.map { it.name })
                HomeWidget.refresh(context)
            }
        }
        Reminders.scheduleAll(context)
    }
}

/** Puts the alarms back after a restart, an app update or a clock change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.scheduleAll(context)
        HomeWidget.refresh(context)
    }
}
