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
        val wasRejected = HomeStore.current.settings.gmailRejectedOn != null
        return try {
            val added = scan(applicationContext)
            Notify.scanFound(applicationContext, added)
            Result.success()
        } catch (e: InboxScanner.ScanError) {
            if (e.rejected && !wasRejected) Notify.gmailRejected(applicationContext)
            Result.success() // Retrying won't fix a refused password or missing details.
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK = "inbox-scan"

        /** Logs in to Gmail and records whether the address and app password were accepted. */
        suspend fun checkLogin(context: Context) = withContext(Dispatchers.IO) {
            val (address, password) = credentials(context)
            recordingLogin { InboxScanner.check(address, password) }
        }

        /** Scans since the last scan (or the last 13 months the first time). Returns how many new suggestions. */
        suspend fun scan(context: Context): Int = withContext(Dispatchers.IO) {
            val (address, password) = credentials(context)
            val today = LocalDate.now()
            val since = HomeStore.current.settings.lastScan?.minusDays(2) ?: today.minusMonths(13)
            val mails = recordingLogin { InboxScanner.fetch(address, password, since) }
            var count = 0
            HomeStore.update { d ->
                val (after, added) = InboxScanner.intake(d, mails, today)
                count = added.size
                after.copy(settings = after.settings.copy(lastScan = today))
            }
            count
        }

        private fun credentials(context: Context): Pair<String, String> {
            HomeStore.init(context)
            val address = HomeStore.current.settings.gmailAddress.trim()
            val password = Secrets.get(context, Secrets.GMAIL_APP_PASSWORD)?.replace(" ", "")
            if (address.isBlank() || password.isNullOrBlank()) {
                throw InboxScanner.ScanError("Add your Gmail address and app password first.")
            }
            return address to password
        }

        private fun <T> recordingLogin(login: () -> T): T {
            val today = LocalDate.now()
            return try {
                login().also { HomeStore.update { d -> d.copy(settings = d.settings.copy(gmailOkOn = today, gmailRejectedOn = null)) } }
            } catch (e: InboxScanner.ScanError) {
                if (e.rejected) HomeStore.update { d -> d.copy(settings = d.settings.copy(gmailRejectedOn = d.settings.gmailRejectedOn ?: today)) }
                throw e
            }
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
