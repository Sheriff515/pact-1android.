package com.pact.app.core

import android.content.Context
import com.pact.app.data.PactPrefs
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Adult-domain list. A copy ships inside the APK (works with no internet, ever). When the phone
 * is online it is refreshed from public lists and cached in app storage for offline use.
 */
object BlocklistManager {
    private const val CACHE_FILE = "adult_domains.txt"
    private const val SEED_ASSET = "adult_domains_seed.txt"

    val SOURCES = listOf(
        "StevenBlack/hosts (porn extension)" to "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn-only/hosts",
        "Sinfonietta/hostfiles (pornography)" to "https://raw.githubusercontent.com/Sinfonietta/hostfiles/master/pornography-hosts"
    )

    @Volatile var adult: BlockSet = BlockSet.EMPTY
        private set
    private val latch = CountDownLatch(1)

    val isLoaded: Boolean get() = latch.count == 0L

    fun ensureLoaded(ctx: Context) {
        if (isLoaded) return
        synchronized(this) {
            if (isLoaded) return
            try {
                var set: Set<String> = emptySet()
                val f = File(ctx.filesDir, CACHE_FILE)
                if (f.exists() && f.length() > 0) {
                    set = try { f.useLines { BlocklistParser.parse(it) } } catch (_: Exception) { emptySet() }
                }
                if (set.size < 5000) {   // missing or damaged cache -> bundled list
                    set = ctx.assets.open(SEED_ASSET).bufferedReader().useLines { BlocklistParser.parse(it) }
                }
                adult = BlockSet(set)
                val prefs = PactPrefs.get(ctx)
                if (prefs.blocklistCount == 0) prefs.blocklistCount = set.size
            } finally {
                latch.countDown()
            }
        }
    }

    /** Unit tests only. */
    internal fun installForTest(domains: Set<String>) { adult = BlockSet(domains); latch.countDown() }

    fun awaitLoaded(timeoutMs: Long) { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }

    sealed class UpdateResult {
        data class Updated(val count: Int, val sources: Int) : UpdateResult()
        data class Failed(val reason: String) : UpdateResult()
    }

    /** Downloads, validates and atomically installs a fresh list. Safe to call from any thread. */
    fun update(ctx: Context): UpdateResult {
        ensureLoaded(ctx)
        val merged = HashSet<String>()
        var ok = 0
        val names = ArrayList<String>()
        for ((name, url) in SOURCES) {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15_000
                conn.readTimeout = 60_000
                conn.setRequestProperty("User-Agent", "PACT-Android/1.0")
                if (conn.responseCode != 200) { conn.disconnect(); continue }
                val parsed = conn.inputStream.bufferedReader().useLines { BlocklistParser.parse(it) }
                conn.disconnect()
                if (parsed.size >= 5000) { merged.addAll(parsed); ok++; names.add(name) }
            } catch (_: Exception) { /* try the next source */ }
        }
        if (ok == 0) return UpdateResult.Failed("Could not reach any blocklist source")
        val current = adult.size
        // Sanity: refuse truncated downloads or lists that shrank dramatically.
        if (merged.size < 5000 || merged.size < current / 2) return UpdateResult.Failed("Downloaded list looked incomplete; kept the old one")
        val tmp = File(ctx.filesDir, "$CACHE_FILE.tmp")
        tmp.bufferedWriter().use { w -> for (d in merged) { w.write(d); w.write("\n") } }
        val dest = File(ctx.filesDir, CACHE_FILE)
        if (!tmp.renameTo(dest)) { dest.delete(); tmp.renameTo(dest) }
        adult = BlockSet(merged)
        val prefs = PactPrefs.get(ctx)
        prefs.blocklistUpdatedAt = System.currentTimeMillis()
        prefs.blocklistCount = merged.size
        prefs.blocklistSource = names.joinToString(" + ")
        return UpdateResult.Updated(merged.size, ok)
    }
}
