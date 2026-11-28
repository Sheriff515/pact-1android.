package com.pact.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pact.app.ui.PactRoot
import com.pact.app.ui.PactTheme

class MainActivity : ComponentActivity() {
    private var restoreSignal by mutableIntStateOf(0)
    private var openOverrideSignal by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            PactTheme {
                PactRoot(
                    restoreSignal = restoreSignal,
                    openOverride = openOverrideSignal,
                    onOverrideHandled = { openOverrideSignal = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: android.content.Intent?) {
        if (i?.getBooleanExtra(EXTRA_RESTORE_PROTECTION, false) == true) {
            restoreSignal += 1
            i.removeExtra(EXTRA_RESTORE_PROTECTION)
        }
        if (i?.getBooleanExtra(EXTRA_OPEN_OVERRIDE, false) == true) {
            openOverrideSignal = true
            i.removeExtra(EXTRA_OPEN_OVERRIDE)
        }
    }

    companion object {
        const val EXTRA_RESTORE_PROTECTION = "restore_protection"
        const val EXTRA_OPEN_OVERRIDE = "open_override"
    }
}
