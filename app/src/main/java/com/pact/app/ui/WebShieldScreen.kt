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
import com.pact.app.core.BlocklistManager
import com.pact.app.core.DnsAction
import com.pact.app.core.DomainUtil
import com.pact.app.core.Policy
import com.pact.app.core.WebVerdict
import com.pact.app.data.CustomDomainEntity
import com.pact.app.data.PactDatabase
import com.pact.app.data.PactPrefs
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WebShieldScreen(shell: Shell) {
    val ctx = LocalContext.current
    val prefs = remember { PactPrefs.get(ctx) }
    val db = remember { PactDatabase.get(ctx) }
    val scope = rememberCoroutineScope()
    val live by rememberLiveStatus()
    val domains by db.domains().observeAll().collectAsState(initial = emptyList())
    val blocked = domains.filter { it.kind == "BLOCK" }
    val approved = domains.filter { it.kind == "APPROVE" }
    var updating by remember { mutableStateOf(false) }
    var educational by remember { mutableStateOf(prefs.educationalMode) }
    var newBlock by remember { mutableStateOf("") }
    var newApprove by remember { mutableStateOf("") }
    var testInput by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("Web shield")

        PactCard {
            StatusRow(
                "VPN domain filter", if (live.vpnRunning) "Running — filtering DNS for every app on Wi-Fi and mobile data" else "NOT running — adult sites are not being filtered",
                if (live.vpnRunning) Level.GOOD else Level.BAD,
                if (live.vpnRunning) null else "Restore", if (live.vpnRunning) null else shell.startProtection
            )
        }

        SectionTitle("Always on (no switch)")
        PactCard {
            AlwaysRow("No access requests for adult sites", "No reason form, no temporary unlock and no emergency override. Same rules in Brave, Chrome and every other browser.")
            AlwaysRow("Adult-site blocklist", "${prefs.blocklistCount} domains • ${prefs.blocklistSource}")
            val upd = prefs.blocklistUpdatedAt
            Text(
                if (upd == 0L) "Using the list built into the app. Updates download automatically when online (every ~12 h)."
                else "Last updated ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(upd))}. The cached copy is used offline.",
                color = PactColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 24.dp, bottom = 6.dp)
            )
            AlwaysRow("SafeSearch enforcement", "Google, Bing, YouTube (strict) and DuckDuckGo are forced into their safe versions")
            AlwaysRow("Suspicious-domain blocking", "Domains that look adult (keywords / .xxx .porn .sex …) are blocked even if not on a list")
            AlwaysRow("Encrypted-DNS bypass blocking", "Browser DNS-over-HTTPS and well-known public resolvers are refused so filtering can't be sidestepped")
            Spacer(Modifier.height(10.dp))
            OutlineButton(if (updating) "Updating..." else "Update blocklist now", enabled = !updating) {
                updating = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { BlocklistManager.update(ctx) }
                    updating = false
                    refresh++
                    shell.snack(when (r) {
                        is BlocklistManager.UpdateResult.Updated -> "Updated: ${r.count} domains from ${r.sources} source(s)."
                        is BlocklistManager.UpdateResult.Failed -> r.reason
                    })
                }
            }
        }

        SectionTitle("Custom blocked websites")
        PactCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = newBlock, onValueChange = { newBlock = it }, singleLine = true, label = { Text("example.com") },
                    modifier = Modifier.weight(1f), colors = fieldColors())
                Spacer(Modifier.width(8.dp))
                SmallButton("Block") {
                    val h = DomainUtil.extractHost(newBlock)
                    if (h == null) shell.snack("That doesn't look like a website address.")
                    else scope.launch { db.domains().upsert(CustomDomainEntity("BLOCK:$h", h, "BLOCK", System.currentTimeMillis())); newBlock = ""; shell.snack("$h is blocked (including its subdomains).") }
                }
            }
            if (blocked.isEmpty()) Text("Nothing here yet.", color = PactColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            for (d in blocked) DomainRow(d.domain) {
                shell.requireOverride("Removing a blocked website loosens your protection.") { scope.launch { db.domains().delete(d.key) } }
            }
        }

        SectionTitle("Approved websites")
        PactCard {
            SwitchRow(
                "Strict mode: approved websites only (optional)", "Off by default so Brave and Chrome browse normally. When on, only educational and approved sites open in browsers PACT can read; everything else is blocked (you can request temporary access).",
                educational
            ) { want ->
                if (want) { educational = true; prefs.educationalMode = true }
                else shell.requireOverride("Turning off approved-websites-only browsing loosens your protection.") { educational = false; prefs.educationalMode = false }
            }
            Text(
                "Built in: search engines (SafeSearch enforced), Wikipedia, Khan Academy, Coursera, edX, W3Schools, Stack Overflow, GitHub, and any .edu, .gov, .ac.xx / .go.ke / .sc.ke site.",
                color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(vertical = 6.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = newApprove, onValueChange = { newApprove = it }, singleLine = true, label = { Text("Approve a website") },
                    modifier = Modifier.weight(1f), colors = fieldColors())
                Spacer(Modifier.width(8.dp))
                SmallButton("Approve") {
                    val h = DomainUtil.extractHost(newApprove)
                    if (h == null) shell.snack("That doesn't look like a website address.")
                    else shell.requireOverride("Approving a new website loosens your protection. (For a quick visit, use 'Request access' on the block screen instead.)") {
                        scope.launch { db.domains().upsert(CustomDomainEntity("APPROVE:$h", h, "APPROVE", System.currentTimeMillis())); newApprove = "" }
                    }
                }
            }
            for (d in approved) DomainRow(d.domain) { scope.launch { db.domains().delete(d.key) } }
            Text("Approving never unblocks anything on the adult blocklist.", color = PactColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }

        SectionTitle("Check a website")
        PactCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = testInput, onValueChange = { testInput = it }, singleLine = true, label = { Text("Paste a web address") },
                    modifier = Modifier.weight(1f), colors = fieldColors())
                Spacer(Modifier.width(8.dp))
                SmallButton("Test") {
                    val h = DomainUtil.extractHost(testInput)
                    testResult = if (h == null) "Not a valid web address." else {
                        val now = System.currentTimeMillis()
                        val dns = Policy.dnsVerdict(h, now)
                        val br = Policy.browserVerdict(h, now, prefs.educationalMode)
                        "$h\nNetwork filter: " + when (dns) {
                            DnsAction.ALLOW -> "allowed"; DnsAction.BLOCK_ADULT -> "BLOCKED (adult blocklist)"
                            DnsAction.BLOCK_CUSTOM -> "BLOCKED (your custom list)"; DnsAction.BLOCK_SUSPICIOUS -> "BLOCKED (looks adult/unsafe)"
                            DnsAction.BLOCK_BYPASS -> "BLOCKED (encrypted-DNS bypass)"
                        } + "\nBrowser rule: " + when (br) {
                            WebVerdict.ALLOW -> "allowed"; WebVerdict.ADULT -> "BLOCKED (adult)"; WebVerdict.CUSTOM -> "BLOCKED (custom)"
                            WebVerdict.SUSPICIOUS -> "BLOCKED (suspicious)"; WebVerdict.UNAPPROVED -> "BLOCKED (not approved)"
                        }
                    }
                }
            }
            testResult?.let { Text(it, color = PactColors.Silver, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
        }

        SectionTitle("What this can and can't do")
        InfoNote(
            "• The filter sees website NAMES, not page contents (HTTPS is encrypted). It cannot judge what is on a page of an unlisted site.\n" +
                "• A brand-new adult site that is on no list and has no telltale name can slip through until lists catch up. The explicit-image detector and approved-sites mode are extra layers.\n" +
                "• Apps that connect to a raw IP address, or use their own private DNS, can bypass DNS filtering.\n" +
                "• If you set Android's \"Private DNS\" to a custom provider, set it to Off or Automatic, otherwise Android may send DNS around PACT (or break your connection).\n" +
                "• Adult sites are checked twice: by the VPN (every browser and app) and by reading the address bar of Brave, Chrome, Firefox, Edge, Opera, Samsung, DuckDuckGo and Vivaldi. Brave's private windows hide the screen from screenshots, and Brave's Tor windows route around DNS, so only the address-bar check covers those.\n• Strict approved-websites mode (if you turn it on) locks out browsers whose address bar PACT can't read.\n" +
                "• Turn on Android's Always-on VPN for PACT (see Setup) so the system restarts it for you.",
            Level.WARN
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AlwaysRow(title: String, detail: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text("✓", color = PactColors.Good, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
        Column {
            Text(title, color = PactColors.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(detail, color = PactColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun DomainRow(domain: String, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(domain, color = PactColors.White, modifier = Modifier.weight(1f))
        TextButton(onClick = onRemove) { Text("Remove", color = PactColors.Bad) }
    }
}
