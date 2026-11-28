package com.pact.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.pact.app.data.PactPrefs
import com.pact.app.vpn.PactVpnService
import kotlinx.coroutines.launch

sealed class Route {
    object Auth : Route()
    object Setup : Route()
    object Tabs : Route()
    data class ScheduleEdit(val id: Long) : Route()
    object Override : Route()
    object Requests : Route()
}

/** Everything a screen needs from the shell. */
class Shell(
    val startProtection: () -> Unit,
    val snack: (String) -> Unit,
    /** Runs [action] only when an emergency override is active; otherwise shows the lock dialog. */
    val requireOverride: (String, () -> Unit) -> Unit,
    val go: (Route) -> Unit
)

@Composable
fun PactRoot(restoreSignal: Int, openOverride: Boolean, onOverrideHandled: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { PactPrefs.get(ctx) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var route by remember {
        mutableStateOf<Route>(
            when {
                !prefs.onboardingDone && !prefs.signedIn && !prefs.accountSkipped -> Route.Auth
                !prefs.onboardingDone -> Route.Setup
                else -> Route.Tabs
            }
        )
    }
    var tab by remember { mutableIntStateOf(0) }
    var gateMessage by remember { mutableStateOf<String?>(null) }

    // --- VPN permission + start -----------------------------------------------------------
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (PactVpnService.permissionIntent(ctx) == null) PactVpnService.start(ctx)
    }
    val startProtection: () -> Unit = {
        val i = PactVpnService.permissionIntent(ctx)
        if (i != null) vpnLauncher.launch(i) else PactVpnService.start(ctx)
    }
    LaunchedEffect(restoreSignal) { if (restoreSignal > 0) startProtection() }
    LaunchedEffect(openOverride) {
        if (openOverride) { route = Route.Override; onOverrideHandled() }
    }

    val shell = remember {
        Shell(
            startProtection = startProtection,
            snack = { m -> scope.launch { snackbar.showSnackbar(m) } },
            requireOverride = { msg, action -> if (prefs.overrideActive) { action() } else { gateMessage = msg } },
            go = { r -> route = r }
        )
    }

    BackHandler(enabled = route != Route.Tabs && route != Route.Auth) {
        route = if (route == Route.Setup && !prefs.onboardingDone) Route.Setup else Route.Tabs
    }

    Scaffold(
        containerColor = PactColors.Navy,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (route == Route.Tabs) {
                NavigationBar(containerColor = PactColors.Panel) {
                    val items = listOf(
                        Triple("Home", Icons.Filled.Home, 0), Triple("Focus", Icons.Filled.Schedule, 1),
                        Triple("Web", Icons.Filled.Shield, 2), Triple("Stats", Icons.Filled.BarChart, 3),
                        Triple("Settings", Icons.Filled.Settings, 4)
                    )
                    for ((label, icon, idx) in items) {
                        NavigationBarItem(
                            selected = tab == idx, onClick = { tab = idx },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White, selectedTextColor = PactColors.Cyan,
                                indicatorColor = PactColors.Blue, unselectedIconColor = PactColors.Muted,
                                unselectedTextColor = PactColors.Muted
                            )
                        )
                    }
                }
            }
        }
    ) { pad ->
        PactBackground {
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (val r = route) {
                    Route.Auth -> AuthFlow(onFinished = { route = if (prefs.onboardingDone) Route.Tabs else Route.Setup })
                    Route.Setup -> SetupScreen(shell, onFinish = { prefs.onboardingDone = true; route = Route.Tabs })
                    Route.Tabs -> when (tab) {
                        0 -> HomeScreen(shell)
                        1 -> SchedulesScreen(shell)
                        2 -> WebShieldScreen(shell)
                        3 -> StatsScreen()
                        else -> SettingsScreen(shell, onSignedOut = { route = Route.Auth })
                    }
                    is Route.ScheduleEdit -> ScheduleEditorScreen(shell, r.id, onClose = { route = Route.Tabs })
                    Route.Override -> OverrideScreen(shell, onClose = { route = Route.Tabs })
                    Route.Requests -> RequestsScreen(onClose = { route = Route.Tabs })
                }
            }
        }
    }

    gateMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { gateMessage = null },
            containerColor = PactColors.Panel,
            title = { Text("Locked", color = PactColors.White) },
            text = { Text("$msg\n\nThis is part of your pact: loosening protection needs an Emergency Override, which has a waiting period.", color = PactColors.Silver) },
            confirmButton = { TextButton(onClick = { gateMessage = null; route = Route.Override }) { Text("Emergency override", color = PactColors.Cyan) } },
            dismissButton = { TextButton(onClick = { gateMessage = null }) { Text("Keep my pact", color = PactColors.Silver) } }
        )
    }
}
