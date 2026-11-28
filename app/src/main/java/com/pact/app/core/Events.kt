package com.pact.app.core

import android.content.Context
import com.pact.app.PactApp
import com.pact.app.data.EventEntity
import com.pact.app.data.PactDatabase
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object Events {
    private val recent = ConcurrentHashMap<String, Long>()

    /** Logs an event; identical (type,target) events within [dedupeMs] are ignored (DNS retries etc.). */
    fun log(ctx: Context, type: String, target: String, label: String = target, detail: String = "", dedupeMs: Long = 0) {
        val now = System.currentTimeMillis()
        if (dedupeMs > 0) {
            val k = "$type|$target"
            val last = recent[k]
            if (last != null && now - last < dedupeMs) return
            recent[k] = now
            if (recent.size > 500) recent.entries.removeIf { now - it.value > dedupeMs }
        }
        val app = ctx.applicationContext
        PactApp.scope.launch(Dispatchers.IO) {
            PactDatabase.get(app).events().insert(EventEntity(type = type, target = target, label = label, timestamp = now, detail = detail))
        }
    }
}
