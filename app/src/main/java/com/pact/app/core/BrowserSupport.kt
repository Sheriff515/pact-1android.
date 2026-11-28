package com.pact.app.core

/** Browser knowledge that needs no Android APIs (unit-tested). */
object BrowserSupport {
    /** Brave stable / beta / nightly / dev all share this prefix, so we never assume one exact package. */
    fun isBrave(pkg: String): Boolean = pkg == "com.brave.browser" || pkg.startsWith("com.brave.browser_") || pkg.startsWith("com.brave.browser.")

    private val chromiumFamily = setOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary")

    private val knownIds: Map<String, List<String>> = mapOf(
        "com.microsoft.emmx" to listOf("com.microsoft.emmx:id/url_bar"),
        "com.opera.browser" to listOf("com.opera.browser:id/url_field"),
        "com.vivaldi.browser" to listOf("com.vivaldi.browser:id/url_bar"),
        "com.sec.android.app.sbrowser" to listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"),
        "com.duckduckgo.mobile.android" to listOf("com.duckduckgo.mobile.android:id/omnibarTextInput"),
        "org.mozilla.firefox" to listOf("org.mozilla.firefox:id/mozac_browser_toolbar_url_view", "org.mozilla.firefox:id/url_bar_title"),
        "org.mozilla.fenix" to listOf("org.mozilla.fenix:id/mozac_browser_toolbar_url_view")
    )

    /** View ids of the address bar for browsers PACT knows. Brave is derived from its package name. */
    fun urlViewIds(pkg: String): List<String>? = when {
        isBrave(pkg) || pkg in chromiumFamily -> listOf("$pkg:id/url_bar")
        else -> knownIds[pkg]
    }

    fun hasKnownAddressBar(pkg: String) = urlViewIds(pkg) != null

    val knownPackages: Set<String> get() = chromiumFamily + knownIds.keys + "com.brave.browser"
}

/** Package names of the social apps that get the video-feed detection profile. */
object SocialApps {
    val X = setOf("com.twitter.android", "com.twitter.android.lite")
    val TIKTOK = setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go")
    val INSTAGRAM = setOf("com.instagram.android", "com.instagram.lite", "com.instagram.barcelona")

    fun isFeedApp(pkg: String) = pkg in X || pkg in TIKTOK || pkg in INSTAGRAM

    /** Feed apps are sampled faster because explicit clips can appear and scroll past quickly. */
    fun scanIntervalMs(pkg: String): Long = if (isFeedApp(pkg)) 1000L else 2000L
}

/** Counts repeated detections in the same app so PACT can escalate: step back -> home -> close app. */
class Escalation(private val windowMs: Long = 90_000) {
    private val strikes = HashMap<String, MutableList<Long>>()

    /** Returns 1 for the first strike inside the window, 2 for the second, 3+ afterwards. */
    fun next(pkg: String, nowMs: Long): Int {
        val list = strikes.getOrPut(pkg) { ArrayList() }
        list.removeAll { nowMs - it > windowMs }
        list.add(nowMs)
        return list.size
    }
}

/** Adult-content protection can never be overridden, unlocked or time-limited. */
object AdultProtection {
    const val CAN_BE_OVERRIDDEN = false
    const val CAN_REQUEST_ACCESS = false
    const val DENIED_MESSAGE = "DENIED. Adult-content protection is permanent. The emergency override, access requests and schedules cannot turn it off."

    /** Called when someone tries to override adult protection. Always refuses. */
    fun requestOverride(): String = DENIED_MESSAGE
}
