package com.homebase.app.email

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.homebase.app.BuildConfig
import com.homebase.app.data.HomeStore
import com.homebase.app.data.Suggestion
import com.homebase.app.system.Notify
import java.time.LocalDate

/**
 * Reads new email notifications (sender, subject and preview) and passes them to the classifier.
 * Only email apps are looked at; everything else is ignored, and nothing leaves the phone.
 */
class EmailNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in watchedApps) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        HomeStore.init(applicationContext)
        if (!HomeStore.current.settings.watchNotifications) return

        val extras = n.extras ?: return
        val from = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        if (from.isBlank() || text.isBlank()) return

        // Gmail: title = sender, text = subject, big text = subject + the start of the message.
        val subject = text.lineSequence().first().trim()
        val body = big.removePrefix(text).trim()
        val today = LocalDate.now()
        val email = EmailClassifier.Email(from = from, subject = subject, body = body, received = today)
        val key = "n:" + (from + "|" + subject).lowercase().hashCode()

        var added: Suggestion? = null
        HomeStore.update { d ->
            val r = EmailIntake.apply(d, key, email, "notification", today)
            added = r.suggestion
            r.data
        }
        added?.let { Notify.found(applicationContext, it, HomeStore.current.settings.currency) }
    }

    companion object {
        val EMAIL_APPS = setOf(
            "com.google.android.gm", // Gmail
            "com.microsoft.office.outlook",
            "com.yahoo.mobile.client.android.mail",
            "ch.protonmail.android",
            "com.samsung.android.email.provider",
            "com.oneplus.mail",
            "com.android.email",
            "com.fsck.k9",
            "net.thunderbird.android",
            "me.bluemail.mail",
            "com.easilydo.mail", // Edison
            "com.readdle.spark",
        )

        /** Test builds also accept notifications posted from adb (com.android.shell). */
        val watchedApps: Set<String> = if (BuildConfig.DEBUG) EMAIL_APPS + "com.android.shell" else EMAIL_APPS
    }
}
