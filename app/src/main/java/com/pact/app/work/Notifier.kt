package com.pact.app.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.pact.app.MainActivity
import com.pact.app.R

object Notifier {
    const val CH_PROTECTION = "pact_protection"
    const val CH_ALERT = "pact_alert"
    const val CH_REPORT = "pact_report"
    const val ID_FOREGROUND = 1001
    const val ID_LAPSE = 1002
    const val ID_REPORT = 1003
    const val ID_ACCESSIBILITY = 1004
    const val ID_FOCUS = 1005

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROTECTION, "Website protection status", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Protection alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Shown immediately if PACT's protection stops working"
                enableVibration(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REPORT, "Daily reports & focus updates", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun openApp(ctx: Context, restore: Boolean = false): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_RESTORE_PROTECTION, restore)
        return PendingIntent.getActivity(
            ctx, if (restore) 1 else 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun foreground(ctx: Context) = NotificationCompat.Builder(ctx, CH_PROTECTION)
        .setSmallIcon(R.drawable.ic_stat_pact)
        .setContentTitle("PACT website protection is ON")
        .setContentText("Adult websites are blocked on Wi-Fi and mobile data.")
        .setOngoing(true)
        .setContentIntent(openApp(ctx))
        .build()

    @Suppress("MissingPermission")
    private fun post(ctx: Context, id: Int, n: android.app.Notification) {
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) { }
    }

    /** Immediate, loud warning: the VPN (website protection) is not running. */
    fun protectionLapse(ctx: Context, reason: String) {
        val n = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_pact)
            .setContentTitle("PACT protection is OFF")
            .setContentText("$reason Tap to restore website protection now.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$reason Adult-website filtering is NOT active until you restore it. Tap to turn it back on."))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx, restore = true))
            .setFullScreenIntent(openApp(ctx, restore = true), true)
            .setOnlyAlertOnce(false)
            .setAutoCancel(false)
            .build()
        post(ctx, ID_LAPSE, n)
    }

    fun clearLapse(ctx: Context) { NotificationManagerCompat.from(ctx).cancel(ID_LAPSE) }

    fun accessibilityLapse(ctx: Context) {
        val n = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_pact)
            .setContentTitle("PACT accessibility service is OFF")
            .setContentText("App blocking, browser rules and explicit-content detection are paused. Tap to fix.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        post(ctx, ID_ACCESSIBILITY, n)
    }

    fun report(ctx: Context, title: String, text: String) {
        val n = NotificationCompat.Builder(ctx, CH_REPORT)
            .setSmallIcon(R.drawable.ic_stat_pact)
            .setContentTitle(title)
            .setContentText(text.lineSequence().firstOrNull() ?: text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        post(ctx, ID_REPORT, n)
    }

    fun focus(ctx: Context, title: String, text: String) {
        val n = NotificationCompat.Builder(ctx, CH_REPORT)
            .setSmallIcon(R.drawable.ic_stat_pact)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(openApp(ctx)).setAutoCancel(true).build()
        post(ctx, ID_FOCUS, n)
    }
}
