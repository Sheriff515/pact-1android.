package com.pact.app.ui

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
import com.pact.app.core.AdultProtection
import com.pact.app.core.Events
import com.pact.app.data.EventType
import com.pact.app.data.PactPrefs
import java.text.DateFormat
import java.util.Date

@Composable
fun OverrideScreen(shell: Shell, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { PactPrefs.get(ctx) }
    val nowMs by rememberNow(500)
    var tick by remember { mutableIntStateOf(0) }   // forces a re-read after button presses
    val state = remember(nowMs, tick) { prefs.overrideState(nowMs) }
    val waitMin = remember(nowMs, tick) { prefs.effectiveWaitMinutes(nowMs) }
    val pending = remember(nowMs, tick) { prefs.pendingWaitInfo() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("Emergency override", onClose)

        PactCard {
            when (state) {
                PactPrefs.OverrideState.IDLE -> {
                    Text("Need to break your pact?", color = PactColors.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Starting an override begins a $waitMin-minute wait. When it ends you can activate it for ${prefs.overrideActiveMinutes} minutes. The wait is the point: it gives the urge time to pass.",
                        color = PactColors.Muted, fontSize = 14.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Start the $waitMin-minute wait") {
                        if (prefs.requestOverride()) { Events.log(ctx, EventType.OVERRIDE, "request", "Override requested"); tick++ }
                    }
                }
                PactPrefs.OverrideState.WAITING -> {
                    Text("Waiting…", color = PactColors.Cyan, fontWeight = FontWeight.Bold)
                    Text(formatCountdown(prefs.overrideReadyAt - nowMs), color = PactColors.White, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Ready at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(prefs.overrideReadyAt))}. You can walk away; the wait keeps running.",
                        color = PactColors.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    OutlineButton("Cancel — I'll keep my pact") { prefs.cancelOverride(); tick++ }
                }
                PactPrefs.OverrideState.READY -> {
                    Text("Your override is ready", color = PactColors.Good, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Activate it only if you really need to. It pauses app blocking and lets you loosen settings for ${prefs.overrideActiveMinutes} minutes.",
                        color = PactColors.Muted, fontSize = 14.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Activate for ${prefs.overrideActiveMinutes} minutes") {
                        if (prefs.activateOverride()) { Events.log(ctx, EventType.OVERRIDE, "activated", "Override activated"); tick++ }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlineButton("Cancel") { prefs.cancelOverride(); tick++ }
                }
                PactPrefs.OverrideState.ACTIVE -> {
                    Text("Override ACTIVE", color = PactColors.Warn, fontWeight = FontWeight.Bold)
                    Text(formatCountdown(prefs.overrideActiveUntil - nowMs), color = PactColors.White, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
                    Text("App blocking is paused and relaxable settings are unlocked. Adult-website protection is still fully on.",
                        color = PactColors.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    OutlineButton("End override now") { prefs.endOverride(); tick++ }
                }
            }
        }

        SectionTitle("Adult-content protection")
        PactCard {
            var denied by remember { mutableStateOf<String?>(null) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(Level.GOOD)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Locked, always", color = PactColors.White, fontWeight = FontWeight.Bold)
                    Text("Adult websites and explicit-content detection can't be overridden, unlocked or timed out. There is no request form for them.",
                        color = PactColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlineButton("Try to override adult protection") {
                denied = AdultProtection.requestOverride()
                Events.log(ctx, EventType.OVERRIDE, "adult-denied", "Adult-protection override attempt (denied)")
            }
            denied?.let { Text(it, color = PactColors.Bad, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp)) }
        }

        SectionTitle("What an override can and can't do")
        PactCard {
            Text("It CAN:", color = PactColors.Good, fontWeight = FontWeight.Bold)
            Text("• Pause schedule-based app blocking\n• Let you edit or delete an active focus activity\n• Let you turn off approved-websites-only browsing, explicit-image detection and the settings guard\n• Let you remove custom blocked sites or approve a new site\n• Let you open Android settings for PACT (permissions, uninstall)",
                color = PactColors.Silver, fontSize = 13.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(10.dp))
            Text("It can NEVER:", color = PactColors.Bad, fontWeight = FontWeight.Bold)
            Text("• Turn off adult-website blocking, SafeSearch, suspicious-domain blocking or the VPN filter\n• Unblock anything on the adult blocklist\n• Switch off or weaken the adult explicit-content detection",
                color = PactColors.Silver, fontSize = 13.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(10.dp))
            Text("Honest limit: PACT is a commitment tool, not a security product. A determined person with the phone in hand can still uninstall PACT or switch off its VPN in Android settings during an override. If they do, PACT warns you immediately and locks browsers while protection is off.",
                color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }

        SectionTitle("Waiting period")
        PactCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Wait before an override", color = PactColors.White, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { prefs.setOverrideWait((waitMin - 15).coerceAtLeast(1)); tick++ }, enabled = state == PactPrefs.OverrideState.IDLE) { Text("−15") }
                Text("  $waitMin min  ", color = PactColors.White, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { prefs.setOverrideWait(waitMin + 15); tick++ }, enabled = state == PactPrefs.OverrideState.IDLE) { Text("+15") }
            }
            Text("Default is 60 minutes. A longer wait applies at once; a SHORTER wait only takes effect after 24 hours, so you can't shorten it in a weak moment.",
                color = PactColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            pending?.let { (m, at) ->
                Text("Pending: $m min from ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(at))}", color = PactColors.Warn, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Override lasts", color = PactColors.White, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { prefs.overrideActiveMinutes = (prefs.overrideActiveMinutes - 5).coerceAtLeast(5); tick++ }) { Text("−5") }
                Text("  ${prefs.overrideActiveMinutes} min  ", color = PactColors.White, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { prefs.overrideActiveMinutes = (prefs.overrideActiveMinutes + 5).coerceAtMost(120); tick++ }) { Text("+5") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
