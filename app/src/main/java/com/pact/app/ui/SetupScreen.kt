package com.pact.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pact.app.data.PactPrefs

private fun safeStart(ctx: Context, i: Intent, fail: () -> Unit) {
    try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { fail() }
}

@Composable
fun SetupScreen(shell: Shell, onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { PactPrefs.get(ctx) }
    val live by rememberLiveStatus()
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val fail = { shell.snack("Couldn't open that screen. Open it manually from Android Settings.") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("Set up PACT", if (prefs.onboardingDone) ({ onFinish() }) else null)
        Text("Follow the steps below. Each one turns green when it is done. No USB debugging or computer is needed.",
            color = PactColors.Muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 8.dp))

        SectionTitle("1 · Website protection (required)")
        PactCard {
            StatusRow("Adult-website blocking (VPN)", if (live.vpnRunning) "Running" else "Tap Turn on, then OK on Android's VPN prompt. PACT never sees your browsing: only website names are checked, on the phone.",
                if (live.vpnRunning) Level.GOOD else Level.BAD, if (live.vpnRunning) null else "Turn on", if (live.vpnRunning) null else shell.startProtection)
            Spacer(Modifier.height(6.dp))
            Text("Recommended: make Android restart it for you. Open VPN settings → PACT ⚙ → switch on \"Always-on VPN\" (and optionally \"Block connections without VPN\").",
                color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(8.dp))
            OutlineButton("Open VPN settings") { safeStart(ctx, Intent(Settings.ACTION_VPN_SETTINGS), fail) }
        }

        SectionTitle("2 · Accessibility service (app blocking, browser rules, detection)")
        PactCard {
            StatusRow("Accessibility service", when {
                live.accConnected -> "Running"
                live.accEnabled -> "Enabled, but not connected yet. Reopen PACT or toggle it off and on."
                else -> "Off"
            }, if (live.accConnected) Level.GOOD else Level.WARN)
            Spacer(Modifier.height(6.dp))
            Text("Why: Android only lets an accessibility service see which app is open. PACT uses that to block apps on schedule, check browser addresses and cover explicit images. Nothing leaves your phone.",
                color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(8.dp))
            InfoNote(
                "If the switch is greyed out (\"Restricted setting\"): this is Android protecting you from sideloaded apps. Tap \"Open PACT app info\", press the ⋮ menu (top-right) → \"Allow restricted settings\", enter your PIN, then come back and enable PACT in Accessibility → Installed apps.",
                Level.WARN
            )
            Spacer(Modifier.height(10.dp))
            OutlineButton("Open PACT app info") {
                safeStart(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")), fail)
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Open Accessibility settings") { safeStart(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), fail) }
        }

        SectionTitle("3 · Notifications")
        PactCard {
            StatusRow("Alerts", if (live.notifications) "Allowed — PACT can warn you the moment protection stops." else "Needed so PACT can warn you immediately if protection stops.",
                if (live.notifications) Level.GOOD else Level.WARN, if (live.notifications) null else "Allow") {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else safeStart(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName), fail)
            }
        }

        SectionTitle("4 · Keep PACT running (Xiaomi / HyperOS)")
        PactCard {
            StatusRow("Battery: no restrictions", if (live.battery) "Done" else "HyperOS may stop PACT in the background unless this is set.",
                if (live.battery) Level.GOOD else Level.WARN)
            Spacer(Modifier.height(6.dp))
            Text("Do all of these on your Redmi:\n" +
                "• Settings → Apps → Manage apps → PACT → Battery saver → \"No restrictions\"\n" +
                "• Same screen → turn on \"Autostart\"\n" +
                "• Open Recent apps, long-press the PACT card → tap the lock icon (so it isn't cleared)",
                color = PactColors.Muted, fontSize = 12.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(10.dp))
            OutlineButton("Open battery settings") { safeStart(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), fail) }
            Spacer(Modifier.height(8.dp))
            OutlineButton("Open Xiaomi Autostart") {
                safeStart(ctx, Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")), fail)
            }
        }

        SectionTitle("5 · Optional extras")
        PactCard {
            Text("Private DNS: if Settings → Connection & sharing → Private DNS is set to a custom provider, change it to Off or Automatic. Otherwise Android can send DNS around PACT.",
                color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(8.dp))
            Text("Uninstall protection can be enabled in Settings → Protection guard.", color = PactColors.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text("Brave: PACT finds it automatically and keeps it usable during focus; adult sites are still blocked inside it.", color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text("Shizuku (optional): if you already run Shizuku, Settings → Shizuku lets PACT keep its accessibility service on and close apps after repeated attempts. PACT works fully without it.", color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }

        Spacer(Modifier.height(18.dp))
        if (!live.accConnected) InfoNote("You can finish now, but app blocking, approved-websites browsing and image detection won't work until the accessibility service is running.", Level.WARN)
        Spacer(Modifier.height(10.dp))
        PrimaryButton(if (prefs.onboardingDone) "Done" else "Finish setup", enabled = live.vpnRunning, onClick = onFinish)
        if (!live.vpnRunning) Text("Turn on website protection (step 1) to finish.", color = PactColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        Spacer(Modifier.height(24.dp))
    }
}
