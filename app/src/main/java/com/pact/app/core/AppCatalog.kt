package com.pact.app.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.inputmethod.InputMethodManager

data class AppEntry(val pkg: String, val label: String)

object AppCatalog {
    fun launchableApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != ctx.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun labelOf(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    /** Apps that must never be blocked or the phone becomes unusable / unsafe (calls, keyboards, launcher). */
    fun alwaysAllowed(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        val out = HashSet<String>()
        out += ctx.packageName
        out += listOf(
            "android", "com.android.systemui", "com.android.vpndialogs", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller", "com.android.incallui", "com.google.android.dialer",
            "com.android.dialer", "com.android.server.telecom", "com.android.phone", "com.android.emergency",
            "com.miui.home", "com.mi.android.globallauncher", "com.miui.voip"
        )
        // every launcher (home screen) app
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .forEach { out += it.activityInfo.packageName }
        // every dialer
        pm.queryIntentActivities(Intent(Intent.ACTION_DIAL), 0).forEach { out += it.activityInfo.packageName }
        // keyboards
        try {
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.forEach { out += it.packageName }
        } catch (_: Exception) { }
        return out
    }

    /** Suggested defaults when creating an activity: dialer + messaging, if installed. */
    fun suggestedEssentials(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        val out = HashSet<String>()
        pm.queryIntentActivities(Intent(Intent.ACTION_DIAL), 0).forEach { out += it.activityInfo.packageName }
        pm.queryIntentActivities(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), 0).forEach { out += it.activityInfo.packageName }
        out += BrowserCatalog.installedBrave(ctx)
        return out.filter { it != ctx.packageName }.toSet()
    }
}

object BrowserCatalog {
    /** Every installed app that registers as a general web browser (handles http:// with no specific host). */
    fun allBrowsers(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com/"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val out = HashSet<String>()
        try {
            for (ri in pm.queryIntentActivities(i, PackageManager.MATCH_ALL)) {
                val f = ri.filter
                if (f == null || f.countDataAuthorities() == 0) out += ri.activityInfo.packageName
            }
        } catch (_: Exception) { }
        out += BrowserSupport.knownPackages.filter { runCatching { pm.getPackageInfo(it, 0) }.isSuccess }
        out += installedBrave(ctx)
        out.remove(ctx.packageName)
        return out
    }

    /** Brave is found by package-name family, so beta/nightly builds and other package IDs are covered. */
    fun installedBrave(ctx: Context): Set<String> = try {
        ctx.packageManager.getInstalledApplications(0).map { it.packageName }.filter { BrowserSupport.isBrave(it) }.toSet()
    } catch (_: Exception) { emptySet() }
}
