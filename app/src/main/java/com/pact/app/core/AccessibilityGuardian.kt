package com.pact.app.core

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import com.pact.app.accessibility.PactAccessibilityService

/**
 * If (and only if) PACT holds WRITE_SECURE_SETTINGS - which an optional Shizuku grant can provide - it puts
 * its own accessibility service back on whenever Android, Xiaomi's cleaner or the user switches it off.
 * Without that permission this does nothing and PACT falls back to alerting you.
 */
object AccessibilityGuardian {
    private var lastKick = 0L

    fun canSelfEnable(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Returns true if it changed something. Safe to call often. */
    @Synchronized
    fun ensureEnabled(ctx: Context): Boolean {
        if (!canSelfEnable(ctx)) return false
        val enabled = Status.accessibilityEnabledInSettings(ctx)
        val connected = Status.accessibilityConnected()
        if (enabled && connected) return false
        val now = System.currentTimeMillis()
        if (now - lastKick < 20_000) return false
        lastKick = now
        return try {
            val me = ComponentName(ctx, PactAccessibilityService::class.java).flattenToString()
            val cr = ctx.contentResolver
            val cur = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
            val parts = cur.split(':').filter { it.isNotBlank() }
            if (enabled && !connected) {   // enabled but dead: toggle to force Android to rebind it
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, parts.filter { it != me }.joinToString(":"))
                Thread.sleep(400)
            }
            val list = (parts.filter { it != me } + me).joinToString(":")
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list)
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (_: Throwable) { false }
    }
}
