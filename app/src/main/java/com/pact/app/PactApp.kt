package com.pact.app

import android.app.Application
import com.pact.app.core.BlocklistManager
import com.pact.app.core.ProtectionState
import com.pact.app.data.PactDatabase
import com.pact.app.work.Notifier
import com.pact.app.work.Scheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PactApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        val db = PactDatabase.get(this)
        // Load the adult blocklist immediately (bundled copy or the cached update).
        scope.launch(Dispatchers.IO) { BlocklistManager.ensureLoaded(this@PactApp) }
        // Keep the in-memory rules (used by the VPN + accessibility services) in sync with Room.
        scope.launch(Dispatchers.IO) { db.schedules().observeAll().collect { ProtectionState.updateSchedules(it) } }
        scope.launch(Dispatchers.IO) { db.domains().observeAll().collect { ProtectionState.updateDomains(it) } }
        scope.launch(Dispatchers.IO) {
            val since = System.currentTimeMillis() - 24L * 3600_000L
            db.requests().observeGranted(since).collect { ProtectionState.updateGrants(it) }
        }
        scope.launch(Dispatchers.IO) { db.events().deleteBefore(System.currentTimeMillis() - 90L * 24 * 3600_000L) }
        Scheduler.ensure(this)
    }

    companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
