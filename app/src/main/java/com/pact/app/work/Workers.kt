package com.pact.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pact.app.auth.CloudBackup
import com.pact.app.core.AccessibilityGuardian
import com.pact.app.core.BlocklistManager
import com.pact.app.core.Events
import com.pact.app.core.ReportBuilder
import com.pact.app.core.Status
import com.pact.app.data.EventType
import com.pact.app.data.PactDatabase
import com.pact.app.data.PactPrefs
import com.pact.app.vpn.PactVpnService
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object Scheduler {
    fun ensure(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        wm.enqueueUniquePeriodicWork(
            "blocklist_update", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BlocklistUpdateWorker>(12, TimeUnit.HOURS).setConstraints(online).build()
        )
        wm.enqueueUniquePeriodicWork(
            "watchdog", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WatchdogWorker>(15, TimeUnit.MINUTES).build()
        )
        // Refresh the adult blocklist right away when the cached copy is more than a day old.
        if (System.currentTimeMillis() - PactPrefs.get(ctx).blocklistUpdatedAt > 24L * 3600_000L) {
            wm.enqueueUniqueWork("blocklist_now", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<BlocklistUpdateWorker>().setConstraints(online).build())
        }
        // Daily report: first run at the chosen hour, then every 24 h.
        val now = LocalDateTime.now()
        val hour = PactPrefs.get(ctx).dailyReportHour
        var next = now.toLocalDate().atTime(hour, 0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delay = java.time.Duration.between(now, next).toMillis()
        wm.enqueueUniquePeriodicWork(
            "daily_report", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<DailyReportWorker>(24, TimeUnit.HOURS).setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        )
        wm.enqueueUniquePeriodicWork(
            "cloud_backup", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS).setConstraints(online).build()
        )
    }
}

class BlocklistUpdateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result =
        when (BlocklistManager.update(applicationContext)) {
            is BlocklistManager.UpdateResult.Updated -> Result.success()
            is BlocklistManager.UpdateResult.Failed -> if (runAttemptCount < 3) Result.retry() else Result.success()
        }
}

/**
 * Every ~15 minutes (Android's minimum): confirms protection is still running and raises an alarm
 * if not. The VPN service itself reports interruptions instantly; this is the safety net for cases
 * where Android killed the process without calling any callback.
 */
class WatchdogWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val prefs = PactPrefs.get(applicationContext)
        if (prefs.protectionArmed && !PactVpnService.running) {
            Notifier.protectionLapse(applicationContext, "Website protection is not running.")
            // Try to bring it back by itself if Android lets us.
            if (Status.vpnPermissionGranted(applicationContext)) {
                try { PactVpnService.start(applicationContext) } catch (_: Exception) { }
            }
        }
        if (prefs.onboardingDone && prefs.useShizuku) AccessibilityGuardian.ensureEnabled(applicationContext)
        if (prefs.onboardingDone && !Status.accessibilityConnected() &&
            (prefs.appBlockingEnabled || prefs.visualDetection || prefs.educationalMode)
        ) Notifier.accessibilityLapse(applicationContext)
        return Result.success()
    }
}

class DailyReportWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val prefs = PactPrefs.get(applicationContext)
        if (!prefs.dailyReport) return Result.success()
        val db = PactDatabase.get(applicationContext)
        val startOfDay = LocalDateTime.now().toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val events = db.events().since(startOfDay)
        val report = ReportBuilder.build(events, db.schedules().getAll().filter { it.enabled })
        Notifier.report(applicationContext, "Your PACT report for today", report.text)
        return Result.success()
    }
}

class BackupWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val prefs = PactPrefs.get(applicationContext)
        if (!prefs.autoBackup || !prefs.signedIn || prefs.sessionLocalOnly) return Result.success()
        return if (CloudBackup.backup(applicationContext).isSuccess) Result.success() else Result.retry()
    }
}

/** Restarts website protection after the phone reboots or PACT is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = PactPrefs.get(context)
        Scheduler.ensure(context)
        if (prefs.protectionArmed) {
            if (Status.vpnPermissionGranted(context)) {
                try { PactVpnService.start(context) } catch (_: Exception) {
                    Notifier.protectionLapse(context, "Website protection could not restart after reboot.")
                }
            } else {
                Notifier.protectionLapse(context, "VPN permission is missing after restart.")
            }
        }
    }
}
