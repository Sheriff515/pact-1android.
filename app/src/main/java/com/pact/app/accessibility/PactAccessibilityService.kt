package com.pact.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.pact.app.MainActivity
import com.pact.app.core.AppCatalog
import com.pact.app.core.BrowserCatalog
import com.pact.app.core.BrowserSupport
import com.pact.app.core.DnsAction
import com.pact.app.core.ShizukuBridge
import com.pact.app.core.SocialApps
import com.pact.app.core.Escalation
import com.pact.app.core.DomainUtil
import com.pact.app.core.Events
import com.pact.app.core.Policy
import com.pact.app.core.ProtectionBus
import com.pact.app.core.ProtectionState
import com.pact.app.core.ScheduleEngine
import com.pact.app.core.WebVerdict
import com.pact.app.data.EventType
import com.pact.app.data.PactPrefs
import com.pact.app.ui.BlockActivity
import com.pact.app.vision.DetectionDiag
import com.pact.app.vision.ExplicitContentClassifier
import com.pact.app.vision.ExplicitJudge
import com.pact.app.vision.SceneAnalyzer
import com.pact.app.vpn.PactVpnService
import com.pact.app.work.Notifier
import java.time.LocalDateTime
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Handles everything that needs to know what is on screen:
 *  - blocks apps during focus schedules,
 *  - enforces approved-website browsing in browsers whose address bar it can read,
 *  - locks browsers if the website-protection VPN stops,
 *  - optionally scans the screen with an on-device classifier,
 *  - guards PACT's own settings against tampering.
 * It never sends anything off the device.
 */
class PactAccessibilityService : AccessibilityService() {

    private lateinit var prefs: PactPrefs
    private lateinit var overlay: OverlayController
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val scanExecutor = Executors.newSingleThreadExecutor()
    private val analyzer by lazy { SceneAnalyzer(applicationContext) }
    private val bg = Executors.newSingleThreadExecutor()
    private val window = ExplicitJudge.SustainWindow()
    private var windowPkg = ""
    private val contentEscalation = Escalation()
    private val adultEscalation = Escalation()
    private var lastFramePositive = false
    private var allowedBrowsers: Set<String> = emptySet()
    private val readableSeen = HashSet<String>()
    private var tickCount = 0

    private var alwaysAllowed: Set<String> = emptySet()
    private var browsers: Set<String> = emptySet()
    private var catalogAt = 0L
    private var currentPkg = ""
    private var lastBlockKey = ""
    private var lastBlockAt = 0L
    private var lastBrowserCheck = 0L
    private var lastActiveIds: Set<Long>? = null
    private var lastLapseToast = 0L
    @Volatile private var scanning = false
    private var lastScanAt = 0L
    private var lastSig: IntArray? = null
    private var lastExplicitAt = 0L

    private val settingsPackages = setOf(
        "com.android.settings", "com.miui.securitycenter", "com.android.packageinstaller",
        "com.google.android.packageinstaller", "com.miui.packageinstaller"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = PactPrefs.get(this)
        overlay = OverlayController(this)
        refreshCatalog(force = true)
        main.removeCallbacks(tick)
        main.post(tick)
        scope.launch {
            // The VPN just blocked a host. If a browser is in front, act NOW rather than waiting for the next event.
            ProtectionBus.webBlocks.collect { ev ->
                val pkg = currentPkg
                if (pkg in browsers) {
                    if (ev.verdict == DnsAction.BLOCK_ADULT) onAdultDnsBlock(pkg, ev.host)
                    else rootInActiveWindow?.let { r -> handleBrowser(pkg, r) }
                }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            try {
                refreshCatalog()
                checkFocusTransitions()
                checkProtectionLapse()
                maybeScan()
                if (++tickCount % 3 == 0) shizukuForegroundCheck()
            } catch (_: Exception) { }
            main.postDelayed(this, 2000)
        }
    }

    private fun refreshCatalog(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - catalogAt < 5 * 60_000L) return
        catalogAt = now
        alwaysAllowed = AppCatalog.alwaysAllowed(this)
        browsers = BrowserCatalog.allBrowsers(this)
        allowedBrowsers = if (prefs.allowBrave) BrowserCatalog.installedBrave(this) else emptySet()
    }

    // ------------------------------------------------------------------ events
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !::prefs.isInitialized) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        try {
            when (event.eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handleWindow(pkg)
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                    if (pkg in browsers) {
                        val t = SystemClock.elapsedRealtime()
                        if (t - lastBrowserCheck > 500) {
                            lastBrowserCheck = t
                            rootInActiveWindow?.let { handleBrowser(pkg, it) }
                        }
                    }
                }
            }
        } catch (_: Exception) { }
    }

    override fun onInterrupt() {}

    private fun handleWindow(eventPkg: String) {
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString() ?: eventPkg
        if (pkg == packageName) return
        currentPkg = pkg
        refreshCatalog()
        if (enforceAppRules(pkg)) return
        if (pkg in browsers && root != null) handleBrowser(pkg, root)
        tamperGuard(pkg, root)
    }

    // ------------------------------------------------------------------ app blocking
    private fun enforceAppRules(pkg: String): Boolean {
        if (!prefs.appBlockingEnabled || prefs.overrideActive) return false
        val active = ScheduleEngine.activeNow(ProtectionState.schedules, LocalDateTime.now())
        if (active.isEmpty()) return false
        if (pkg in alwaysAllowed || pkg in allowedBrowsers) return false
        if (ScheduleEngine.isPackageAllowed(active, pkg)) return false
        if (ProtectionState.hasAppGrant(pkg, System.currentTimeMillis())) return false

        val key = "APP:$pkg"
        val t = SystemClock.elapsedRealtime()
        if (key == lastBlockKey && t - lastBlockAt < 1500) return true
        lastBlockKey = key; lastBlockAt = t

        val label = AppCatalog.labelOf(this, pkg)
        val schedule = active.first()
        val ends = ScheduleEngine.endsAt(schedule, LocalDateTime.now())
        Events.log(this, EventType.APP_BLOCK, pkg, label, schedule.name)
        performGlobalAction(GLOBAL_ACTION_HOME)
        overlay.show(
            OverlayController.Spec(
                kind = "APP",
                title = "$label is blocked",
                message = "Focus time: ${schedule.name}, until ${"%02d:%02d".format(ends.hour, ends.minute)}.\nYou made a pact. Keep it.",
                primary = "Back to focus",
                secondary = "Request access",
                onSecondary = { openBlockScreen(BlockActivity.KIND_APP, pkg, label, "Blocked during \"${schedule.name}\"") },
                autoDismissMs = 12_000
            )
        )
        return true
    }

    // ------------------------------------------------------------------ browsers
    private fun handleBrowser(pkg: String, root: android.view.accessibility.AccessibilityNodeInfo) {
        val educational = prefs.educationalMode && !prefs.overrideActive
        val raw = UrlReader.read(root, pkg)
        val host = raw?.let { DomainUtil.extractHost(it) }
        if (host == null) {
            // Approved-sites-only mode needs a readable address bar; browsers that never show one are locked out in that mode.
            if (educational && raw == null && pkg !in readableSeen && !BrowserSupport.hasKnownAddressBar(pkg)) {
                blockWeb(pkg, pkg, WebVerdict.UNAPPROVED, unsupportedBrowser = true)
            }
            return
        }
        readableSeen += pkg
        val verdict = Policy.browserVerdict(host, System.currentTimeMillis(), educational)
        if (verdict == WebVerdict.ALLOW) return
        if (verdict == WebVerdict.ADULT) adultBlock(pkg, host) else blockWeb(pkg, host, verdict, false)
    }

    /**
     * PERMANENT adult block. No request form, no report form, no unlock, no override, no timer.
     * Order matters: cover the screen first (so nothing is visible), then leave the page, then leave the app.
     */
    private fun adultBlock(pkg: String, host: String) {
        val t = SystemClock.elapsedRealtime()
        val key = "ADULT:$host"
        if (key == lastBlockKey && t - lastBlockAt < 1500) return
        lastBlockKey = key; lastBlockAt = t
        Events.log(this, EventType.WEB_ADULT, host, host, dedupeMs = 30_000)
        overlay.show(
            OverlayController.Spec(
                kind = "ADULT", opaque = true,
                title = "Adult website blocked",
                message = "$host is permanently blocked.\nThere is no way to unlock it.",
                primary = "Close", buttonDelayMs = 1500, autoDismissMs = 8_000
            )
        )
        val strike = adultEscalation.next(pkg, System.currentTimeMillis())
        performGlobalAction(GLOBAL_ACTION_BACK)                                    // leave the page inside the browser
        main.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 350)        // then leave the browser
        if (strike >= 2) closeApp(pkg)                                             // repeated attempts: stop the browser (Shizuku only)
    }

    /** DNS just refused an adult host while a browser is in front. Act at once if it is (or can't be told apart from) the page. */
    private fun onAdultDnsBlock(pkg: String, host: String) {
        val root = rootInActiveWindow
        val urlHost = root?.let { UrlReader.read(it, pkg) }?.let { DomainUtil.extractHost(it) }
        val related = urlHost == null || DomainUtil.parents(urlHost).any { it in DomainUtil.parents(host) }
        if (related) adultBlock(pkg, urlHost ?: host)
    }

    private fun blockWeb(pkg: String, host: String, verdict: WebVerdict, unsupportedBrowser: Boolean) {
        val key = "WEB:$host"
        val t = SystemClock.elapsedRealtime()
        if (key == lastBlockKey && t - lastBlockAt < 2500) return
        lastBlockKey = key; lastBlockAt = t

        val type = when (verdict) {
            WebVerdict.CUSTOM -> EventType.WEB_CUSTOM
            WebVerdict.SUSPICIOUS -> EventType.WEB_SUSPICIOUS
            else -> EventType.BROWSER_UNAPPROVED
        }
        Events.log(this, type, host, host, dedupeMs = 30_000)
        performGlobalAction(GLOBAL_ACTION_HOME)

        val spec = if (unsupportedBrowser) OverlayController.Spec(
            kind = "WEB", title = "This browser can't be checked",
            message = "Approved-websites mode needs a browser PACT can read (Brave, Chrome, Firefox, Edge, Opera, Samsung Internet). Please use Brave.",
            primary = "OK", autoDismissMs = 10_000
        ) else {
            val why = when (verdict) {
                WebVerdict.CUSTOM -> "is on your custom blocklist."
                WebVerdict.SUSPICIOUS -> "looks like an adult or unsafe site."
                else -> "is not on your approved-websites list."
            }
            OverlayController.Spec(
                kind = "WEB", title = "Website blocked", message = "$host $why",
                primary = "Close", secondary = "Request access",
                onSecondary = { openBlockScreen(BlockActivity.KIND_SITE, host, host, "Website $why") },
                autoDismissMs = 10_000
            )
        }
        overlay.show(spec)
    }

    /** Stops an app completely. Only possible when the optional Shizuku integration is running and permitted. */
    private fun closeApp(pkg: String) {
        if (pkg == packageName || !prefs.useShizuku) return
        bg.execute { if (ShizukuBridge.isPermitted()) ShizukuBridge.forceStop(pkg) }
    }

    /** Optional: ask the window manager (via Shizuku) who is in front, in case an accessibility event was missed. */
    private fun shizukuForegroundCheck() {
        if (!prefs.useShizuku || !ShizukuBridge.isPermitted()) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isInteractive) return
        bg.execute {
            val fp = ShizukuBridge.focusedPackage()
            if (fp != null && fp != currentPkg && fp != packageName) main.post { handleWindow(fp) }
        }
    }

    // ------------------------------------------------------------------ protection lapse (VPN down)
    private fun checkProtectionLapse() {
        if (!prefs.protectionArmed) return
        val vpnUp = PactVpnService.running
        if (vpnUp) {
            if (overlay.kind == "LAPSE") overlay.dismiss()
            return
        }
        if (currentPkg in browsers) {
            if (overlay.kind != "LAPSE") {
                performGlobalAction(GLOBAL_ACTION_HOME)
                overlay.show(
                    OverlayController.Spec(
                        kind = "LAPSE", opaque = true,
                        title = "Website protection is OFF",
                        message = "PACT's VPN stopped, so adult-site filtering is not working. Browsers stay locked until protection is restored.",
                        primary = "Restore protection now", dismissOnPrimary = true,
                        onPrimary = {
                            startActivity(
                                Intent(this, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    .putExtra(MainActivity.EXTRA_RESTORE_PROTECTION, true)
                            )
                        }
                    )
                )
            }
        } else {
            val t = SystemClock.elapsedRealtime()
            if (t - lastLapseToast > 60_000) {
                lastLapseToast = t
                Toast.makeText(this, "PACT website protection is OFF - open PACT to restore it", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ------------------------------------------------------------------ focus notifications
    private fun checkFocusTransitions() {
        val active = ScheduleEngine.activeNow(ProtectionState.schedules, LocalDateTime.now())
        val ids = active.map { it.id }.toSet()
        val prev = lastActiveIds
        lastActiveIds = ids
        if (prev == null || prev == ids) return
        if (ids.isNotEmpty() && ids != prev) {
            val s = active.first()
            val ends = ScheduleEngine.endsAt(s, LocalDateTime.now())
            Notifier.focus(this, "Focus started: ${s.name}", "Until ${"%02d:%02d".format(ends.hour, ends.minute)}. Only allowed apps will open.")
        } else if (ids.isEmpty()) {
            Notifier.focus(this, "Focus session finished", "Nice work. Apps are available again.")
        }
    }

    // ------------------------------------------------------------------ tamper guard
    private fun tamperGuard(pkg: String, root: android.view.accessibility.AccessibilityNodeInfo?) {
        if (!prefs.tamperGuard || prefs.overrideActive || !prefs.onboardingDone) return
        if (pkg !in settingsPackages || root == null) return
        if (!UrlReader.screenContains(root, "PACT")) return
        val key = "TAMPER:$pkg"
        val t = SystemClock.elapsedRealtime()
        if (key == lastBlockKey && t - lastBlockAt < 2500) return
        lastBlockKey = key; lastBlockAt = t
        performGlobalAction(GLOBAL_ACTION_HOME)
        overlay.show(
            OverlayController.Spec(
                kind = "TAMPER", title = "PACT settings are locked",
                message = "Changing PACT's permissions, VPN or installation needs an Emergency Override (it has a waiting period).",
                primary = "OK", secondary = "Open Emergency Override",
                onSecondary = {
                    startActivity(Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(MainActivity.EXTRA_OPEN_OVERRIDE, true))
                },
                autoDismissMs = 8_000
            )
        )
    }

    // ------------------------------------------------------------------ visual detection
    private fun maybeScan() {
        if (!prefs.visualDetection || scanning || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isInteractive) return
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (km.isKeyguardLocked) return
        if (overlay.isShowing) return
        val pkg = currentPkg
        if (pkg.isEmpty() || pkg in alwaysAllowed) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastScanAt < SocialApps.scanIntervalMs(pkg)) return
        lastScanAt = now
        scanning = true
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, scanExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    try {
                        val hb = result.hardwareBuffer
                        val hw = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                        if (hw != null) {
                            val sw = hw.copy(Bitmap.Config.ARGB_8888, false)
                            hw.recycle()
                            if (sw != null) processBitmap(sw, pkg)
                        }
                        hb.close()
                    } catch (_: Throwable) { } finally { scanning = false }
                }

                override fun onFailure(errorCode: Int) {
                    lastScanFailureCode = errorCode
                    if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) DetectionDiag.protectedScreens++
                    // Optional fallback: Shizuku's shell `screencap` (still can't see secure windows).
                    if (prefs.useShizuku && (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR || errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS)) {
                        bg.execute {
                            try { ShizukuBridge.screencap()?.let { processBitmap(it, pkg) } } catch (_: Throwable) { } finally { scanning = false }
                        }
                    } else scanning = false
                }
            })
        } catch (_: Throwable) { scanning = false }
    }

    /** Runs on a background thread. [sw] is a full-resolution software bitmap and is recycled here. */
    private fun processBitmap(sw: Bitmap, pkg: String) {
        val small = Bitmap.createScaledBitmap(sw, ExplicitContentClassifier.SIZE, ExplicitContentClassifier.SIZE, true)
        // unchanged screen -> reuse the last verdict instead of re-running the models (battery)
        val sig = IntArray(256)
        for (y in 0 until 16) for (x in 0 until 16) {
            val p = small.getPixel(x * 14, y * 14)
            sig[y * 16 + x] = ((p shr 16 and 0xFF) + (p shr 8 and 0xFF) + (p and 0xFF)) / 3
        }
        val prev = lastSig
        lastSig = sig
        var same = false
        if (prev != null) {
            var diff = 0
            for (i in sig.indices) diff += kotlin.math.abs(sig[i] - prev[i])
            same = diff / 256 < 3
        }
        val level = prefs.detectionLevel
        val positive: Boolean
        if (same && DetectionDiag.lastEvidence != null) {
            positive = lastFramePositive
        } else {
            val ev = analyzer.analyze(sw, small)
            if (ev == null) { small.recycle(); sw.recycle(); return }
            positive = ExplicitJudge.framePositive(ev, level)
            DetectionDiag.lastEvidence = ev
            DetectionDiag.scansDone++
        }
        small.recycle(); sw.recycle()
        lastFramePositive = positive
        if (pkg != windowPkg) { window.reset(); windowPkg = pkg }
        val trigger = window.add(SystemClock.elapsedRealtime(), positive, level)
        DetectionDiag.lastPackage = pkg
        DetectionDiag.lastPositive = positive
        DetectionDiag.windowPositives = window.positives()
        DetectionDiag.windowSize = window.size()
        DetectionDiag.lastAt = System.currentTimeMillis()
        if (trigger) {
            window.reset()
            main.post { onExplicitDetected(pkg) }
        }
    }

    private fun onExplicitDetected(pkg: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastExplicitAt < 3000) return
        lastExplicitAt = now
        val strike = contentEscalation.next(pkg, System.currentTimeMillis())
        val feed = SocialApps.isFeedApp(pkg)
        Events.log(this, EventType.CONTENT_DETECTED, pkg, AppCatalog.labelOf(this, pkg), "strike $strike")
        overlay.show(
            OverlayController.Spec(
                kind = "CONTENT", opaque = true,
                title = "Explicit content covered",
                message = "PACT detected explicit sexual content and covered it. Detection is automatic and not perfect, and it never blocks ordinary videos on purpose.",
                primary = "Close", buttonDelayMs = 2500, autoDismissMs = 20_000
            )
        )
        when {
            feed && strike == 1 -> performGlobalAction(GLOBAL_ACTION_BACK)   // leave the post / reel but stay in the app
            else -> performGlobalAction(GLOBAL_ACTION_HOME)
        }
        if (strike >= 3) closeApp(pkg)
        lastSig = null
    }

    /** Settings -> "Test the cover screen". Exercises the overlay only; NO detection is involved. */
    fun runCoverTest(adult: Boolean) {
        main.post {
            overlay.show(
                OverlayController.Spec(
                    kind = "TEST", opaque = true,
                    title = if (adult) "Adult website blocked" else "Explicit content covered",
                    message = "This is only a TEST of the cover screen. No detection ran and nothing was blocked.",
                    primary = "Close", buttonDelayMs = 1000, autoDismissMs = 6_000
                )
            )
        }
    }

    // ------------------------------------------------------------------ helpers
    private fun openBlockScreen(kind: String, target: String, label: String, reason: String) {
        startActivity(BlockActivity.intent(this, kind, target, label, reason))
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        main.removeCallbacks(tick)
        scope.cancel()
        if (::overlay.isInitialized) overlay.dismiss()
        scanExecutor.shutdown()
        bg.shutdown()
        if (::prefs.isInitialized && prefs.onboardingDone) Notifier.accessibilityLapse(this)
        super.onDestroy()
    }

    companion object {
        @Volatile var instance: PactAccessibilityService? = null
        @Volatile var lastScanFailureCode: Int = 0
    }
}
