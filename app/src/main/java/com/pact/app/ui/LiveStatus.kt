package com.pact.app.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.pact.app.core.AccessibilityGuardian
import com.pact.app.core.ShizukuBridge
import com.pact.app.core.Status
import kotlinx.coroutines.delay

data class LiveStatus(
    val vpnRunning: Boolean,
    val vpnPermission: Boolean,
    val accEnabled: Boolean,
    val accConnected: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
    val admin: Boolean,
    val shizukuInstalled: Boolean,
    val shizukuRunning: Boolean,
    val shizukuPermitted: Boolean,
    val secureSettings: Boolean
)

fun readLiveStatus(ctx: Context) = LiveStatus(
    vpnRunning = Status.vpnRunning(),
    vpnPermission = Status.vpnPermissionGranted(ctx),
    accEnabled = Status.accessibilityEnabledInSettings(ctx),
    accConnected = Status.accessibilityConnected(),
    notifications = Status.notificationsAllowed(ctx),
    battery = Status.batteryUnrestricted(ctx),
    admin = Status.deviceAdminActive(ctx),
    shizukuInstalled = ShizukuBridge.isInstalled(ctx),
    shizukuRunning = ShizukuBridge.isRunning(),
    shizukuPermitted = ShizukuBridge.isPermitted(),
    secureSettings = AccessibilityGuardian.canSelfEnable(ctx)
)

@Composable
fun rememberLiveStatus(): State<LiveStatus> {
    val ctx = LocalContext.current
    return produceState(readLiveStatus(ctx)) {
        while (true) { value = readLiveStatus(ctx); delay(1500) }
    }
}
