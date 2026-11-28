package com.pact.app.core

import android.content.ComponentName
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.pact.app.accessibility.PactAccessibilityService
import com.pact.app.vpn.PactVpnService

/** Live answers to "is each protection actually running right now?" */
object Status {
    fun vpnRunning(): Boolean = PactVpnService.running
    fun vpnPermissionGranted(ctx: Context): Boolean = PactVpnService.permissionIntent(ctx) == null

    fun accessibilityEnabledInSettings(ctx: Context): Boolean {
        val me = ComponentName(ctx, PactAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any {
            val c = ComponentName.unflattenFromString(it)
            c != null && c == me
        }
    }

    fun accessibilityConnected(): Boolean = PactAccessibilityService.instance != null
    fun notificationsAllowed(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun batteryUnrestricted(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    fun deviceAdminActive(ctx: Context): Boolean {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        return dpm.isAdminActive(ComponentName(ctx, PactDeviceAdmin::class.java))
    }
}
