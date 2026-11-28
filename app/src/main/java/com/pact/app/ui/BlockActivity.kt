package com.pact.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pact.app.MainActivity
import com.pact.app.core.Events
import com.pact.app.data.AccessRequestEntity
import com.pact.app.data.EventType
import com.pact.app.data.PactDatabase
import com.pact.app.data.PactPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shown from the block overlay. Lets the user ask for temporary access to an app or site by writing a
 * justification and waiting out a cooling-off period. It is NEVER used for adult content: adult blocks have
 * no form, no request and no timer.
 */
class BlockActivity : ComponentActivity() {

    private data class Args(val kind: String, val target: String, val label: String, val reason: String)

    private var args by mutableStateOf(Args(KIND_APP, "", "", ""))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readArgs(intent)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { goHome() }
        })
        setContent {
            PactTheme {
                PactBackground {
                    BlockScreen(
                        kind = args.kind, target = args.target, label = args.label, reason = args.reason,
                        onHome = { goHome() },
                        onOpenOverride = {
                            startActivity(Intent(this, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                .putExtra(MainActivity.EXTRA_OPEN_OVERRIDE, true))
                            finish()
                        },
                        onLaunchApp = { pkg ->
                            packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
                            finish()
                        },
                        onDone = { finish() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readArgs(intent)
    }

    private fun readArgs(i: Intent) {
        val k = i.getStringExtra(EXTRA_KIND)
        if (k != KIND_APP && k != KIND_SITE) { goHome(); return }   // adult content never gets a form
        args = Args(
            i.getStringExtra(EXTRA_KIND) ?: KIND_APP, i.getStringExtra(EXTRA_TARGET) ?: "",
            i.getStringExtra(EXTRA_LABEL) ?: "", i.getStringExtra(EXTRA_REASON) ?: ""
        )
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val KIND_APP = "APP"
        const val KIND_SITE = "SITE"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_TARGET = "target"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_REASON = "reason"
        const val GRANT_MINUTES = 15

        fun intent(ctx: Context, kind: String, target: String, label: String, reason: String) =
            Intent(ctx, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_KIND, kind).putExtra(EXTRA_TARGET, target)
                .putExtra(EXTRA_LABEL, label).putExtra(EXTRA_REASON, reason)
    }
}

@Composable
private fun BlockScreen(
    kind: String, target: String, label: String, reason: String,
    onHome: () -> Unit, onOpenOverride: () -> Unit, onLaunchApp: (String) -> Unit, onDone: () -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val db = remember { PactDatabase.get(ctx) }
    val prefs = remember { PactPrefs.get(ctx) }
    val scope = rememberCoroutineScope()
    val nowMs by rememberNow(500)
    val targetType = if (kind == BlockActivity.KIND_APP) "APP" else "SITE"

    var justification by remember(target, kind) { mutableStateOf("") }
    var requestId by remember(target, kind) { mutableLongStateOf(0L) }
    var request by remember(target, kind) { mutableStateOf<AccessRequestEntity?>(null) }

    // resume an earlier waiting request for the same target
    LaunchedEffect(target, kind) {
        if (target.isNotEmpty()) {
            db.requests().findWaiting(targetType, target)?.let { requestId = it.id }
        }
    }
    LaunchedEffect(requestId) {
        while (requestId != 0L) { request = db.requests().get(requestId); delay(700) }
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        PactLogo(96.dp)
        Spacer(Modifier.height(10.dp))
        Text(
            if (kind == BlockActivity.KIND_APP) "$label is blocked" else "Website blocked",
            color = PactColors.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(if (kind == BlockActivity.KIND_APP) reason else "$label — $reason", color = PactColors.Muted, textAlign = TextAlign.Center, fontSize = 14.sp)
        Spacer(Modifier.height(24.dp))

        val req = request
        when {
            req == null || req.status == "EXPIRED" || req.status == "CANCELLED" || req.status == "GRANTED" && req.grantedUntil <= nowMs -> {
                PactCard {
                    Text("Request access", color = PactColors.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Explain why you need this. You'll then wait ${prefs.requestWaitMinutes} minute(s); if you still want it afterwards you get access for ${BlockActivity.GRANT_MINUTES} minutes. Every request is logged in your reports.",
                        color = PactColors.Muted, fontSize = 13.sp, lineHeight = 19.sp)
                    Spacer(Modifier.height(10.dp))
                    JustificationField(justification) { justification = it }
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Submit request", enabled = justification.trim().length >= 20 && target.isNotEmpty()) {
                        scope.launch {
                            val now = System.currentTimeMillis()
                            val id = db.requests().insert(AccessRequestEntity(targetType = targetType, target = target, label = label,
                                justification = justification.trim(), requestedAt = now,
                                availableAt = now + prefs.requestWaitMinutes * 60_000L, status = "WAITING"))
                            Events.log(ctx, EventType.REQUEST, target, label, justification.trim())
                            requestId = id
                        }
                    }
                }
            }
            req != null && req.status == "WAITING" && nowMs < req.availableAt -> {
                PactCard {
                    Text("Waiting…", color = PactColors.Cyan, fontWeight = FontWeight.Bold)
                    Text(formatCountdown(req.availableAt - nowMs), color = PactColors.White, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Use the time to decide whether you really need it.", color = PactColors.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    OutlineButton("Cancel request") { scope.launch { db.requests().update(req.copy(status = "CANCELLED")); requestId = 0; request = null } }
                }
            }
            req != null && req.status == "WAITING" -> {
                PactCard {
                    Text("Your access is ready", color = PactColors.Good, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Use it for ${BlockActivity.GRANT_MINUTES} minutes. Then the block returns.", color = PactColors.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton("Use access") {
                        scope.launch {
                            db.requests().update(req.copy(status = "GRANTED", grantedUntil = System.currentTimeMillis() + BlockActivity.GRANT_MINUTES * 60_000L))
                            if (kind == BlockActivity.KIND_APP) onLaunchApp(target) else onDone()
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlineButton("Never mind") { scope.launch { db.requests().update(req.copy(status = "CANCELLED")); requestId = 0; request = null } }
                }
                if (kind == BlockActivity.KIND_SITE) Text("After tapping, go back to your browser and reload the page. It can take about a minute for the browser to forget the earlier block.",
                    color = PactColors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            }
            else -> {
                PactCard { Text("Access is active.", color = PactColors.Good); PrimaryButton("Close", onClick = onDone) }
            }
        }

        Spacer(Modifier.height(18.dp))
        OutlineButton("Go to home screen", onClick = onHome)
        TextButton(onClick = onOpenOverride) { Text("Emergency override", color = PactColors.Muted) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun JustificationField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { onChange(it.take(300)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
        label = { Text("Why do you need this? (20+ characters)") }, colors = fieldColors(),
        supportingText = { Text("${value.trim().length}/20 minimum", color = PactColors.Muted) }
    )
}
