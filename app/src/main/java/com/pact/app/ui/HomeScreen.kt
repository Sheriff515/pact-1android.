package com.pact.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pact.app.core.ScheduleEngine
import com.pact.app.core.toSpec
import com.pact.app.data.EventType
import com.pact.app.data.PactDatabase
import com.pact.app.data.PactPrefs
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

@Composable
fun HomeScreen(shell: Shell) {
    val ctx = LocalContext.current
    val prefs = remember { PactPrefs.get(ctx) }
    val db = remember { PactDatabase.get(ctx) }
    val nowMs by rememberNow(1000)
    val live by rememberLiveStatus()
    val schedules by db.schedules().observeAll().collectAsState(initial = emptyList())
    val startOfDay = remember(LocalDateTime.now().toLocalDate()) {
        LocalDateTime.now().toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    val events by remember(startOfDay) { db.events().observeSince(startOfDay) }.collectAsState(initial = emptyList())

    val now = LocalDateTime.now()
    val enabled = schedules.filter { it.enabled }.map { it.toSpec() }
    val active = ScheduleEngine.activeNow(enabled, now)
    val next = ScheduleEngine.nextStart(enabled, now)
    val ov = prefs.overrideState(nowMs)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PactLogo(52.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("PACT", color = PactColors.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                Text("Keep me true to my word.", color = PactColors.Muted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(16.dp))

        // ---- permanent website protection ----
        val vpnOk = live.vpnRunning
        PactCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (vpnOk) Icons.Filled.Shield else Icons.Filled.Warning, contentDescription = null,
                    tint = if (vpnOk) PactColors.Good else PactColors.Bad, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (vpnOk) "Website protection is ON" else "Website protection is OFF",
                        color = PactColors.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        if (vpnOk) "Adult sites are blocked 24/7 on Wi-Fi and mobile data, signed in or not. It has no off switch."
                        else "Adult-site filtering is NOT working right now. Browsers are locked until it is restored.",
                        color = PactColors.Muted, fontSize = 13.sp, lineHeight = 18.sp
                    )
                }
            }
            if (!vpnOk) {
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Restore protection now", onClick = shell.startProtection)
            } else {
                Spacer(Modifier.height(8.dp))
                Text("${prefs.blocklistCount} domains on the blocklist • SafeSearch enforced", color = PactColors.Silver, fontSize = 12.sp)
            }
        }

        if (!live.accConnected) {
            Spacer(Modifier.height(12.dp))
            PactCard(onClick = { shell.go(Route.Setup) }) {
                Text("Accessibility service is off", color = PactColors.Warn, fontWeight = FontWeight.Bold)
                Text(
                    "App blocking, approved-sites browsing, the browser lock and explicit-content detection are paused. Tap to finish setup.",
                    color = PactColors.Muted, fontSize = 13.sp, lineHeight = 18.sp
                )
            }
        }

        // ---- focus ----
        SectionTitle("Focus")
        PactCard {
            if (active.isNotEmpty()) {
                val a = active.first()
                val ends = ScheduleEngine.endsAt(a, now)
                Text("Focus is active", color = PactColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(a.name, color = PactColors.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Ends ${ScheduleEngine.formatMinute(ends.hour * 60 + ends.minute)}  •  ${ScheduleEngine.formatDuration(Duration.between(now, ends))} left",
                    color = PactColors.Silver, fontSize = 14.sp)
                Text("${a.allowedPackages.size} apps allowed (plus calls, keyboard and home screen)", color = PactColors.Muted, fontSize = 12.sp)
                if (ov == PactPrefs.OverrideState.ACTIVE)
                    Text("Emergency override is active: app blocking is paused.", color = PactColors.Warn, fontSize = 12.sp)
            } else if (next != null) {
                Text("Next up", color = PactColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(next.first.name, color = PactColors.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                val d = Duration.between(now, next.second)
                Text("Starts ${ScheduleEngine.formatMinute(next.second.hour * 60 + next.second.minute)} (in ${ScheduleEngine.formatDuration(d)})", color = PactColors.Silver)
            } else {
                Text("No focus activities yet", color = PactColors.White, fontWeight = FontWeight.Bold)
                Text("Open the Focus tab to create your first daily or weekly schedule.", color = PactColors.Muted, fontSize = 13.sp)
            }
        }

        // ---- today ----
        SectionTitle("Today")
        val appBlocks = events.count { it.type == EventType.APP_BLOCK }
        val webBlocks = events.count { it.type == EventType.WEB_ADULT || it.type == EventType.WEB_CUSTOM || it.type == EventType.WEB_SUSPICIOUS || it.type == EventType.BROWSER_UNAPPROVED }
        val content = events.count { it.type == EventType.CONTENT_DETECTED }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Apps stopped", appBlocks, Modifier.weight(1f))
            StatTile("Sites blocked", webBlocks, Modifier.weight(1f))
            StatTile("Screens covered", content, Modifier.weight(1f))
        }

        // ---- override ----
        SectionTitle("Emergency")
        PactCard(onClick = { shell.go(Route.Override) }) {
            when (ov) {
                PactPrefs.OverrideState.ACTIVE -> {
                    Text("Emergency override ACTIVE", color = PactColors.Warn, fontWeight = FontWeight.Bold)
                    Text("${formatCountdown(prefs.overrideActiveUntil - nowMs)} left. Adult-site protection is still on.", color = PactColors.Muted, fontSize = 13.sp)
                }
                PactPrefs.OverrideState.WAITING -> {
                    Text("Override requested", color = PactColors.Cyan, fontWeight = FontWeight.Bold)
                    Text("Available in ${formatCountdown(prefs.overrideReadyAt - nowMs)}", color = PactColors.Muted, fontSize = 13.sp)
                }
                PactPrefs.OverrideState.READY -> {
                    Text("Override ready", color = PactColors.Good, fontWeight = FontWeight.Bold)
                    Text("Tap to activate it.", color = PactColors.Muted, fontSize = 13.sp)
                }
                PactPrefs.OverrideState.IDLE -> {
                    Text("Emergency override", color = PactColors.White, fontWeight = FontWeight.Bold)
                    Text("Needs a ${prefs.effectiveWaitMinutes(nowMs)}-minute wait. Never turns off adult-site protection.", color = PactColors.Muted, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun StatTile(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = PactColors.Panel, shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, PactColors.Border)) {
        Column(Modifier.padding(14.dp)) {
            Text("$value", color = PactColors.Cyan, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, color = PactColors.Muted, fontSize = 12.sp)
        }
    }
}
