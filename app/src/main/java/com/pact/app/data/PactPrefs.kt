package com.pact.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * All small settings. NOTE: there is intentionally NO setting that turns adult-website protection,
 * SafeSearch, suspicious-domain blocking or encrypted-DNS-bypass blocking off. They are always on.
 */
class PactPrefs private constructor(ctx: Context) {
    private val sp: SharedPreferences = ctx.applicationContext.getSharedPreferences("pact_prefs", Context.MODE_PRIVATE)

    private fun b(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun setB(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    private fun i(k: String, d: Int) = sp.getInt(k, d)
    private fun setI(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    private fun l(k: String, d: Long) = sp.getLong(k, d)
    private fun setL(k: String, v: Long) = sp.edit().putLong(k, v).apply()
    private fun s(k: String, d: String) = sp.getString(k, d) ?: d
    private fun setS(k: String, v: String) = sp.edit().putString(k, v).apply()

    // ---- Onboarding / account -------------------------------------------------------------
    var onboardingDone: Boolean get() = b("onboarding_done", false); set(v) = setB("onboarding_done", v)
    var accountSkipped: Boolean get() = b("account_skipped", false); set(v) = setB("account_skipped", v)

    // ---- Permanent protection state (never user-disableable) ------------------------------
    /** Set once the website-protection VPN has been started. From then on an interruption is an alarm. */
    var protectionArmed: Boolean get() = b("protection_armed", false); set(v) = setB("protection_armed", v)
    var lastVpnStopAt: Long get() = l("last_vpn_stop", 0L); set(v) = setL("last_vpn_stop", v)

    // ---- Relaxable settings (changing them to a weaker value requires an active override) ---
    var appBlockingEnabled: Boolean get() = b("app_blocking", true); set(v) = setB("app_blocking", v)
    /** Default-deny browsing: only approved/educational sites open in browsers. */
    var educationalMode: Boolean get() = b("educational_mode", false); set(v) = setB("educational_mode", v)
    var visualDetection: Boolean get() = b("visual_detection", true); set(v) = setB("visual_detection", v)
    /** 0 = relaxed, 1 = balanced, 2 = strict */
    var detectionLevel: Int get() = i("detection_level", 1); set(v) = setI("detection_level", v)
    var tamperGuard: Boolean get() = b("tamper_guard", true); set(v) = setB("tamper_guard", v)
    /** Brave (all variants) is not blocked by focus schedules merely for being a browser. Website filtering still applies. */
    var allowBrave: Boolean get() = b("allow_brave", true); set(v) = setB("allow_brave", v)
    /** Use Shizuku features when it is running and permitted. Optional; PACT never depends on it. */
    var useShizuku: Boolean get() = b("use_shizuku", true); set(v) = setB("use_shizuku", v)
    var requestWaitMinutes: Int get() = i("request_wait", 5); set(v) = setI("request_wait", v)

    // ---- Preferences (free to change) ------------------------------------------------------
    /** Upstream DNS used by the filter: 1.1.1.3 (adult-filtering) by default. */
    var upstreamDns: String get() = s("upstream_dns", "1.1.1.3"); set(v) = setS("upstream_dns", v)
    var dailyReport: Boolean get() = b("daily_report", true); set(v) = setB("daily_report", v)
    var dailyReportHour: Int get() = i("daily_report_hour", 21); set(v) = setI("daily_report_hour", v)
    var autoBackup: Boolean get() = b("auto_backup", false); set(v) = setB("auto_backup", v)

    // ---- Blocklist info --------------------------------------------------------------------
    var blocklistUpdatedAt: Long get() = l("bl_updated", 0L); set(v) = setL("bl_updated", v)
    var blocklistCount: Int get() = i("bl_count", 0); set(v) = setI("bl_count", v)
    var blocklistSource: String get() = s("bl_source", "Bundled seed list"); set(v) = setS("bl_source", v)

    // ---- Emergency override ----------------------------------------------------------------
    var overrideWaitMinutes: Int get() = i("ov_wait", 60); private set(v) = setI("ov_wait", v)
    var overrideActiveMinutes: Int get() = i("ov_active", 30); set(v) = setI("ov_active", v)
    private var pendingWait: Int get() = i("ov_wait_pending", 0); set(v) = setI("ov_wait_pending", v)
    private var pendingWaitAt: Long get() = l("ov_wait_pending_at", 0L); set(v) = setL("ov_wait_pending_at", v)
    var overrideReadyAt: Long get() = l("ov_ready_at", 0L); private set(v) = setL("ov_ready_at", v)
    var overrideActiveUntil: Long get() = l("ov_active_until", 0L); private set(v) = setL("ov_active_until", v)

    // ---- Account session -------------------------------------------------------------------
    var sessionEmail: String get() = s("sess_email", ""); set(v) = setS("sess_email", v)
    var sessionUid: String get() = s("sess_uid", ""); set(v) = setS("sess_uid", v)
    var sessionIdToken: String get() = s("sess_id", ""); set(v) = setS("sess_id", v)
    var sessionRefreshToken: String get() = s("sess_refresh", ""); set(v) = setS("sess_refresh", v)
    var sessionExpiresAt: Long get() = l("sess_exp", 0L); set(v) = setL("sess_exp", v)
    var sessionLocalOnly: Boolean get() = b("sess_local", false); set(v) = setB("sess_local", v)
    var localHash: String get() = s("local_hash", ""); set(v) = setS("local_hash", v)
    var localEmail: String get() = s("local_email", ""); set(v) = setS("local_email", v)
    var localSalt: String get() = s("local_salt", ""); set(v) = setS("local_salt", v)
    var lastBackupAt: Long get() = l("last_backup", 0L); set(v) = setL("last_backup", v)

    val signedIn: Boolean get() = sessionEmail.isNotEmpty()

    fun clearSession() {
        sessionEmail = ""; sessionUid = ""; sessionIdToken = ""; sessionRefreshToken = ""
        sessionExpiresAt = 0; sessionLocalOnly = false
    }

    // ---- Emergency override state machine -------------------------------------------------
    enum class OverrideState { IDLE, WAITING, READY, ACTIVE }

    private fun applyPendingWait(now: Long) {
        if (pendingWait > 0 && now >= pendingWaitAt) { overrideWaitMinutes = pendingWait; pendingWait = 0; pendingWaitAt = 0 }
    }

    fun overrideState(now: Long = System.currentTimeMillis()): OverrideState {
        if (now < overrideActiveUntil) return OverrideState.ACTIVE
        val ready = overrideReadyAt
        if (ready > 0) {
            if (now < ready) return OverrideState.WAITING
            if (now < ready + READY_WINDOW_MS) return OverrideState.READY
            overrideReadyAt = 0   // lapsed
        }
        return OverrideState.IDLE
    }

    val overrideActive: Boolean get() = overrideState() == OverrideState.ACTIVE

    fun requestOverride(now: Long = System.currentTimeMillis()): Boolean {
        applyPendingWait(now)
        if (overrideState(now) != OverrideState.IDLE) return false
        overrideReadyAt = now + overrideWaitMinutes * 60_000L
        return true
    }

    fun cancelOverride() { overrideReadyAt = 0 }

    fun activateOverride(now: Long = System.currentTimeMillis()): Boolean {
        if (overrideState(now) != OverrideState.READY) return false
        overrideActiveUntil = now + overrideActiveMinutes * 60_000L
        overrideReadyAt = 0
        return true
    }

    fun endOverride() { overrideActiveUntil = 0 }

    /** Longer waits apply at once; SHORTER waits only take effect after 24 hours (anti-impulse). */
    fun setOverrideWait(minutes: Int, now: Long = System.currentTimeMillis()) {
        applyPendingWait(now)
        val m = minutes.coerceIn(1, 1440)
        if (m >= overrideWaitMinutes) { overrideWaitMinutes = m; pendingWait = 0; pendingWaitAt = 0 }
        else { pendingWait = m; pendingWaitAt = now + 24L * 3600_000L }
    }

    fun pendingWaitInfo(): Pair<Int, Long>? = if (pendingWait > 0) pendingWait to pendingWaitAt else null

    fun effectiveWaitMinutes(now: Long = System.currentTimeMillis()): Int { applyPendingWait(now); return overrideWaitMinutes }

    companion object {
        const val READY_WINDOW_MS = 2L * 3600_000L
        @Volatile private var inst: PactPrefs? = null
        fun get(ctx: Context): PactPrefs = inst ?: synchronized(this) { inst ?: PactPrefs(ctx).also { inst = it } }
    }
}
