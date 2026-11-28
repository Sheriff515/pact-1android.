package com.pact.app.ui

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pact.app.auth.AuthManager
import com.pact.app.auth.CloudBackup
import com.pact.app.core.PactDeviceAdmin
import com.pact.app.core.ShizukuBridge
import com.pact.app.vision.DetectionDiag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.pact.app.data.PactPrefs
import com.pact.app.work.Scheduler
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(shell: Shell, onSignedOut: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { PactPrefs.get(ctx) }
    val scope = rememberCoroutineScope()
    val live by rememberLiveStatus()

    var appBlocking by remember { mutableStateOf(prefs.appBlockingEnabled) }
    var visual by remember { mutableStateOf(prefs.visualDetection) }
    var level by remember { mutableIntStateOf(prefs.detectionLevel) }
    var tamper by remember { mutableStateOf(prefs.tamperGuard) }
    var reqWait by remember { mutableIntStateOf(prefs.requestWaitMinutes) }
    var dailyReport by remember { mutableStateOf(prefs.dailyReport) }
    var reportHour by remember { mutableIntStateOf(prefs.dailyReportHour) }
    var autoBackup by remember { mutableStateOf(prefs.autoBackup) }
    var dns by remember { mutableStateOf(prefs.upstreamDns) }
    var busy by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var allowBrave by remember { mutableStateOf(prefs.allowBrave) }
    var useShizuku by remember { mutableStateOf(prefs.useShizuku) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("Settings")

        // ---------------- account ----------------
        SectionTitle("Account")
        PactCard {
            if (prefs.signedIn) {
                Text(prefs.sessionEmail, color = PactColors.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(if (prefs.sessionLocalOnly) "Offline account (this phone only)" else "Cloud account", color = PactColors.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlineButton("Sign out") {
                    AuthManager.signOut(ctx)
                    onSignedOut()
                }
                Text("Signing out never turns protection off. Blocking works without an account.", color = PactColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            } else {
                Text("Not signed in", color = PactColors.White, fontWeight = FontWeight.Bold)
                Text("All protection works without an account. An account only adds optional cloud backup.", color = PactColors.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                PrimaryButton("Sign in or create account") { onSignedOut() }
            }
        }

        SectionTitle("Cloud backup (optional)")
        PactCard {
            if (!AuthManager.cloudConfigured) {
                InfoNote("Not set up in this build. Cloud backup needs a free Firebase project — the README explains how (\"Optional: cloud accounts and backup\"). Everything else works without it.", Level.WARN)
            } else if (!prefs.signedIn || prefs.sessionLocalOnly) {
                Text("Sign in with a cloud account to back up your schedules and blocked-site lists.", color = PactColors.Muted, fontSize = 13.sp)
            } else {
                val last = prefs.lastBackupAt
                Text(if (last == 0L) "No backup yet." else "Last backup: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last))}",
                    color = PactColors.Silver, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmallButton(if (busy) "Working…" else "Back up now", Modifier.weight(1f)) {
                        if (!busy) { busy = true; scope.launch {
                            val r = CloudBackup.backup(ctx); busy = false
                            shell.snack(r.fold({ "Backup saved." }, { it.message ?: "Backup failed." }))
                        } }
                    }
                    SmallButton("Restore", Modifier.weight(1f)) {
                        if (!busy) { busy = true; scope.launch {
                            val r = CloudBackup.restore(ctx); busy = false
                            shell.snack(r.fold({ "Restored: $it item(s) added." }, { it.message ?: "Restore failed." }))
                        } }
                    }
                }
                SwitchRow("Daily automatic backup", "Backs up once a day when online (cloud accounts only).", autoBackup) { autoBackup = it; prefs.autoBackup = it }
                Text("Restore only ADDS missing schedules and lists; it never removes protection.", color = PactColors.Muted, fontSize = 12.sp)
            }
        }

        // ---------------- relaxable settings ----------------
        SectionTitle("Focus & blocking")
        PactCard {
            SwitchRow("Block apps during focus schedules", "Needs the accessibility service. Turning this off needs an emergency override.", appBlocking) { want ->
                if (want) { appBlocking = true; prefs.appBlockingEnabled = true }
                else shell.requireOverride("App blocking is part of your pact.") { appBlocking = false; prefs.appBlockingEnabled = false }
            }
            Divider()
            SwitchRow(
                "Always allow Brave during focus",
                "Brave isn't blocked just for being a browser (all Brave versions are detected automatically). Websites are still filtered: adult sites are blocked in Brave exactly as in Chrome.",
                allowBrave
            ) { allowBrave = it; prefs.allowBrave = it }
            Divider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Access-request wait", color = PactColors.White, fontWeight = FontWeight.SemiBold)
                    Text("How long you wait after explaining why you need a blocked app or site.", color = PactColors.Muted, fontSize = 12.sp)
                }
                OutlinedButton(onClick = {
                    val v = (reqWait - 5).coerceAtLeast(1)
                    shell.requireOverride("Shortening the wait loosens your protection.") { reqWait = v; prefs.requestWaitMinutes = v }
                }) { Text("−") }
                Text("  $reqWait m  ", color = PactColors.White, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { reqWait = (reqWait + 5).coerceAtMost(120); prefs.requestWaitMinutes = reqWait }) { Text("+") }
            }
        }

        SectionTitle("Explicit-image detection")
        PactCard {
            SwitchRow("Detect explicit sexual videos and images", "On-device only. Covers X, TikTok, Instagram and every other app. Needs the accessibility service and Android 11+. Turning it off needs an override.", visual) { want ->
                if (want) { visual = true; prefs.visualDetection = true }
                else shell.requireOverride("Explicit-image detection is part of your protection.") { visual = false; prefs.visualDetection = false }
            }
            Text("Sensitivity", color = PactColors.Silver, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Relaxed", "Balanced", "Strict").forEachIndexed { idx, label ->
                    FilterChip(selected = level == idx, onClick = {
                        if (idx >= level) { level = idx; prefs.detectionLevel = idx }
                        else shell.requireOverride("Lowering the sensitivity loosens your protection.") { level = idx; prefs.detectionLevel = idx }
                    }, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(8.dp))
            InfoNote(
                "How it decides: two separate AI models must agree (an image classifier AND a detector that looks for exposed genitalia), and they must keep agreeing over several samples about a second apart. " +
                    "Swimwear, gym, dance, fashion, kissing, ordinary skin, even nudity on its own, never trigger it. Ordinary TikToks, Reels and X videos are left alone.\n\n" +
                    "Honest limits: it recognises explicit nudity, which is a proxy for 'explicit sexual activity', not the act itself. It will miss clips that are partly covered, dark, tiny or very brief, and can still be wrong occasionally. " +
                    "It can't see screens an app protects from screenshots (those appear black), checks about once a second in X, TikTok and Instagram and every 2 seconds elsewhere, " +
                    "and only works while the accessibility service is running. Sound isn't muted by the cover; PACT also leaves the post or app.", Level.WARN
            )
        }
        DetectionDiagCard()


        SectionTitle("Protection guard")
        PactCard {
            SwitchRow("Guard PACT's settings", "While on, Android's settings pages that show PACT (permissions, VPN, uninstall) are covered unless an override is active.", tamper) { want ->
                if (want) { tamper = true; prefs.tamperGuard = true }
                else shell.requireOverride("The settings guard is part of your protection.") { tamper = false; prefs.tamperGuard = false }
            }
            Divider()
            val enableAdmin: () -> Unit = {
                val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(ctx, PactDeviceAdmin::class.java))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Makes PACT harder to uninstall on impulse. PACT gets no control over your phone.")
                try { ctx.startActivity(i) } catch (_: Exception) { shell.snack("Couldn't open the device-admin screen.") }
            }
            StatusRow(
                "Uninstall protection",
                if (live.admin) "Active: Android makes you deactivate PACT as device admin before it can be uninstalled." else "Optional. Adds an extra step before PACT can be uninstalled.",
                if (live.admin) Level.GOOD else Level.OFF,
                if (live.admin) null else "Enable",
                if (live.admin) null else enableAdmin
            )
            PactCardLink("Emergency override") { shell.go(Route.Override) }
        }

        SectionTitle("Shizuku (optional)")
        ShizukuCard(shell, live, useShizuku) { useShizuku = it; prefs.useShizuku = it }

        SectionTitle("Network")
        PactCard {
            Text("DNS provider used by the filter", color = PactColors.White, fontWeight = FontWeight.SemiBold)
            Text("PACT checks every name itself first; this is who answers the allowed ones.", color = PactColors.Muted, fontSize = 12.sp)
            val options = listOf("1.1.1.3" to "Cloudflare Family (also filters adult sites) — recommended", "1.1.1.1" to "Cloudflare", "8.8.8.8" to "Google")
            options.forEach { (ip, label) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = dns == ip, onClick = { dns = ip; prefs.upstreamDns = ip })
                    Text(label, color = PactColors.Silver, fontSize = 13.sp)
                }
            }
            Text("Takes effect immediately for new lookups. Works on Wi-Fi and mobile data.", color = PactColors.Muted, fontSize = 12.sp)
        }

        SectionTitle("Reports")
        PactCard {
            SwitchRow("Daily report notification", "A short summary of what PACT stopped today.", dailyReport) { dailyReport = it; prefs.dailyReport = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Send at", color = PactColors.White, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { reportHour = (reportHour + 23) % 24; prefs.dailyReportHour = reportHour; Scheduler.ensure(ctx) }) { Text("−") }
                Text("  %02d:00  ".format(reportHour), color = PactColors.White, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { reportHour = (reportHour + 1) % 24; prefs.dailyReportHour = reportHour; Scheduler.ensure(ctx) }) { Text("+") }
            }
        }

        SectionTitle("More")
        PactCard {
            PactCardLink("Setup checklist & permissions") { shell.go(Route.Setup) }
            Divider()
            PactCardLink("Access request history") { shell.go(Route.Requests) }
            Divider()
            PactCardLink(if (showAbout) "Hide: what PACT can and can't do" else "What PACT can and can't do") { showAbout = !showAbout }
            if (showAbout) {
                Spacer(Modifier.height(8.dp))
                Text(ABOUT_TEXT, color = PactColors.Silver, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        Text("PACT 1.1.0", color = PactColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 14.dp))
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PactCardLink(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 12.dp, horizontal = 0.dp)) {
        Text(text, color = PactColors.Cyan, modifier = Modifier.fillMaxWidth(), fontSize = 15.sp)
    }
}

private const val ABOUT_TEXT =
    "PACT is a self-discipline tool. It raises the effort needed to break your own rules; it is not an unbreakable lock.\n\n" +
        "WORKS: website filtering by name (all apps, Wi-Fi and mobile data, offline with the cached list), SafeSearch, custom blocked sites, schedule-based app blocking, approved-sites-only browsing in supported browsers, on-device explicit-image checks, reports, override waiting period, instant warning if protection stops.\n\n" +
        "LIMITS: HTTPS pages can't be read, so unlisted sites can only be caught by name or by the image detector; the image detector is imperfect and can't see protected screens; apps using raw IPs or private DNS can bypass the DNS filter; browsers PACT can't read aren't held to the approved-sites rule (they're locked in that mode); a person with full control of the phone can remove PACT or its permissions in Android settings during an override; Android or Xiaomi battery managers can stop PACT unless you set it to 'No restrictions' (see Setup)."


@Composable
private fun DetectionDiagCard() {
    val tick by rememberNow(1500)
    val d = DetectionDiag
    val ev = d.lastEvidence
    fun pct(v: Float) = "%.0f%%".format(v * 100)
    Spacer(Modifier.height(10.dp))
    PactCard {
        Text("Detection diagnostics (live)", color = PactColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        val age = if (d.lastAt == 0L) "no scan yet" else "${((tick - d.lastAt) / 1000).coerceAtLeast(0)}s ago"
        Text("Models: classifier ${if (d.classifierError == null) "ok" else "ERROR " + d.classifierError}, detector ${if (d.detectorLoaded) "ok" else d.detectorError ?: "not loaded yet"}",
            color = PactColors.Silver, fontSize = 12.sp)
        Text("Last scan: $age in ${d.lastPackage.ifEmpty { "-" }} • scans: ${d.scansDone} • protected screens skipped: ${d.protectedScreens}", color = PactColors.Silver, fontSize = 12.sp)
        if (ev != null) {
            Text("porn ${pct(ev.porn)} • hentai ${pct(ev.hentai)} • sexy ${pct(ev.sexy)} (sexy never triggers)", color = PactColors.Muted, fontSize = 12.sp)
            Text("exposed genitalia ${pct(ev.genital)} • breast/buttocks ${pct(ev.breastOrButt)} • detector ran: ${ev.detectorRan}", color = PactColors.Muted, fontSize = 12.sp)
            Text("Frame counted as explicit: ${d.lastPositive} • streak ${d.windowPositives}/${d.windowSize}", color = PactColors.Muted, fontSize = 12.sp)
        } else Text("Open another app (for example Brave or X) and come back to see live scores here.", color = PactColors.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        val ctx = LocalContext.current
        Text("Plumbing test (no detection involved):", color = PactColors.Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
            SmallButton("Adult block screen", Modifier.weight(1f)) {
                val svc = com.pact.app.accessibility.PactAccessibilityService.instance
                if (svc == null) android.widget.Toast.makeText(ctx, "Accessibility service isn't running", android.widget.Toast.LENGTH_SHORT).show() else svc.runCoverTest(true)
            }
            SmallButton("Explicit cover screen", Modifier.weight(1f)) {
                val svc = com.pact.app.accessibility.PactAccessibilityService.instance
                if (svc == null) android.widget.Toast.makeText(ctx, "Accessibility service isn't running", android.widget.Toast.LENGTH_SHORT).show() else svc.runCoverTest(false)
            }
        }
    }
}

@Composable
private fun ShizukuCard(shell: Shell, live: LiveStatus, use: Boolean, onUse: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    PactCard {
        val level: Level
        val text: String
        when {
            !live.shizukuInstalled -> { level = Level.OFF; text = "Not installed. Totally optional: PACT's blocking works fully without it." }
            !live.shizukuRunning -> { level = Level.WARN; text = "Installed but not running. Open Shizuku and start it (wireless debugging or root)." }
            !live.shizukuPermitted -> { level = Level.WARN; text = "Running. PACT hasn't been allowed inside Shizuku yet." }
            else -> { level = Level.GOOD; text = "Connected. PACT can use the extras below." }
        }
        val needAllow = live.shizukuRunning && !live.shizukuPermitted
        val allow: () -> Unit = { ShizukuBridge.requestPermission() }
        StatusRow("Shizuku", text, level, if (needAllow) "Allow" else null, if (needAllow) allow else null)
        if (live.shizukuPermitted) {
            SwitchRow(
                "Use Shizuku features",
                "Closes an app completely after repeated attempts, keeps PACT's accessibility service on, double-checks the front app, and offers a screenshot fallback.",
                use, onChange = onUse
            )
            val grant: () -> Unit = {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { ShizukuBridge.grantSecureSettings(ctx) }
                    shell.snack(if (ok) "Granted. PACT can now keep its accessibility service on by itself."
                    else "Android refused. On HyperOS turn on Developer options → \"USB debugging (Security settings)\", then try again.")
                }
            }
            StatusRow(
                "Self-protection",
                if (live.secureSettings) "Granted: PACT re-enables its own accessibility service if it gets switched off." else "Not granted yet.",
                if (live.secureSettings) Level.GOOD else Level.WARN,
                if (live.secureSettings) null else "Grant", if (live.secureSettings) null else grant
            )
            Spacer(Modifier.height(6.dp))
            OutlineButton("Harden background running") {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { ShizukuBridge.hardenBackground(ctx) }
                    shell.snack(if (ok) "Done: PACT is exempted from background limits." else "Shizuku didn't answer. Try again.")
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        if (live.shizukuInstalled) {
            OutlineButton("Open Shizuku") {
                ctx.packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)?.let { ctx.startActivity(it) }
            }
            Spacer(Modifier.height(8.dp))
        }
        InfoNote(
            "Shizuku gives PACT adb-level (shell) rights. It does NOT let PACT read other apps' videos, bypass protected screens, or skip Android 15's rules, so video inspection uses Android's accessibility screenshot either way. " +
                "After a reboot, Shizuku must be started again before these extras work; PACT's blocking never depends on it.", Level.WARN
        )
    }
}
