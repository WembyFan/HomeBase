package com.homebase.app.email

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.homebase.app.data.HomeStore
import com.homebase.app.data.Secrets
import com.homebase.app.system.Notify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** The daily inbox scan, and the "Scan now" button. */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        HomeStore.init(applicationContext)
        if (!HomeStore.current.settings.scanDaily) return Result.success()
        return try {
            val added = scan(applicationContext)
            Notify.scanFound(applicationContext, added)
            Result.success()
        } catch (e: InboxScanner.ScanError) {
            Result.success() // Wrong password etc.: shown next time "Scan now" is used; don't retry all day.
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK = "inbox-scan"

        /** Scans since the last scan (or the last 13 months the first time). Returns how many new suggestions. */
        suspend fun scan(context: Context): Int = withContext(Dispatchers.IO) {
            HomeStore.init(context)
            val s = HomeStore.current.settings
            val password = Secrets.get(context, Secrets.GMAIL_APP_PASSWORD)
            if (s.gmailAddress.isBlank() || password.isNullOrBlank()) {
                throw InboxScanner.ScanError("Add your Gmail address and app password first.")
            }
            val today = LocalDate.now()
            val since = s.lastScan?.minusDays(2) ?: today.minusMonths(13)
            val mails = InboxScanner.fetch(s.gmailAddress.trim(), password.replace(" ", ""), since)
            var count = 0
            HomeStore.update { d ->
                val (after, added) = InboxScanner.intake(d, mails, today)
                count = added.size
                after.copy(settings = after.settings.copy(lastScan = today))
            }
            count
        }

        fun schedule(context: Context, on: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!on) {
                wm.cancelUniqueWork(WORK)
                return
            }
            val request = PeriodicWorkRequestBuilder<ScanWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(1, TimeUnit.HOURS)
                .build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
