package com.homebase.app.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.homebase.app.MainActivity
import com.homebase.app.R
import com.homebase.app.data.Suggestion
import com.homebase.app.data.friendly
import com.homebase.app.data.money
import java.time.LocalDate

object Notify {
    private const val CH_REMINDERS = "reminders"
    private const val CH_EMAIL = "email"

    private const val ID_MORNING = 1
    private const val ID_BINS = 2
    private const val ID_EMAIL = 3
    private const val ID_GMAIL = 4

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Bins, bills, renewals, trials and chores"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_EMAIL, "Found in email", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Bills, subscriptions and renewals spotted in your email"
            },
        )
    }

    private fun open(context: Context, tab: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, tab.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    @Suppress("MissingPermission")
    private fun post(context: Context, id: Int, n: NotificationCompat.Builder) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        runCatching { nm.notify(id, n.build()) }
    }

    fun morning(context: Context, lines: List<String>) {
        if (lines.isEmpty()) return
        val title = if (lines.size == 1) "Today" else "${lines.size} things today"
        val style = NotificationCompat.InboxStyle().also { s -> lines.take(7).forEach { s.addLine(it) } }
        post(
            context, ID_MORNING,
            NotificationCompat.Builder(context, CH_REMINDERS)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(lines.first())
                .setStyle(style)
                .setContentIntent(open(context, "today"))
                .setAutoCancel(true),
        )
    }

    fun bins(context: Context, names: List<String>) {
        if (names.isEmpty()) return
        val what = names.joinToString(" + ")
        post(
            context, ID_BINS,
            NotificationCompat.Builder(context, CH_REMINDERS)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Bins out tonight")
                .setContentText("$what collected tomorrow")
                .setContentIntent(open(context, "home"))
                .setAutoCancel(true),
        )
    }

    fun found(context: Context, s: Suggestion, currency: String) {
        val bits = buildList {
            s.amount?.let { add(money(it, currency)) }
            s.date?.let { add((if (s.dateGuessed) "around " else "") + it.friendly(LocalDate.now()).removePrefix("on ")) }
        }.joinToString(" · ")
        val change = if (s.amount != null && s.previousAmount != null) s.amount - s.previousAmount else 0.0
        val title = when {
            change >= 0.005 -> "${s.name} price up ${money(change, currency)}"
            s.updatesId != null -> "Update ${s.name}?"
            else -> "${s.name}: ${s.kind.label.lowercase()}"
        }
        post(
            context, ID_EMAIL,
            NotificationCompat.Builder(context, CH_EMAIL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(if (bits.isEmpty()) "Found in your email. Tap to review." else "$bits. Tap to review.")
                .setContentIntent(open(context, "today"))
                .setAutoCancel(true),
        )
    }

    fun scanFound(context: Context, count: Int) {
        if (count <= 0) return
        post(
            context, ID_EMAIL,
            NotificationCompat.Builder(context, CH_EMAIL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Found $count thing${if (count == 1) "" else "s"} in your inbox")
                .setContentText("Bills, subscriptions or renewals to review")
                .setContentIntent(open(context, "today"))
                .setAutoCancel(true),
        )
    }

    fun gmailRejected(context: Context) {
        post(
            context, ID_GMAIL,
            NotificationCompat.Builder(context, CH_REMINDERS)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Gmail scan stopped")
                .setContentText("Gmail no longer accepts the app password. Tap to add a new one.")
                .setContentIntent(open(context, MainActivity.SETTINGS))
                .setAutoCancel(true),
        )
    }
}
