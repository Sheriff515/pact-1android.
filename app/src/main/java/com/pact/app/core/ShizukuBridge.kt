package com.pact.app.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * OPTIONAL Shizuku integration. Everything here is reflection-based and wrapped in try/catch, so:
 *  - PACT builds and runs identically with or without Shizuku installed,
 *  - every function simply returns false / null when Shizuku is absent, stopped, or not permitted.
 * Nothing in PACT's core blocking calls this in a way that can fail the block.
 *
 * What Shizuku does give PACT (it runs commands with Android's "shell" identity, same as `adb shell`):
 *   force-stop an app, battery/standby whitelisting, grant PACT WRITE_SECURE_SETTINGS (so PACT can re-enable
 *   its own accessibility service), read the focused window, take a screenshot with `screencap`.
 * What it does NOT give: any ability to read another app's video, bypass FLAG_SECURE/DRM, or skip Android 15's
 * consent rules. Video inspection still relies on the AccessibilityService screenshot API.
 */
object ShizukuBridge {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private val PKG_REGEX = Regex("^[A-Za-z0-9_.]+$")
    private val io = Executors.newCachedThreadPool { r -> Thread(r, "pact-shizuku").apply { isDaemon = true } }

    private val shizukuClass: Class<*>? by lazy {
        try { Class.forName("rikka.shizuku.Shizuku") } catch (_: Throwable) { null }
    }

    private fun call(name: String, vararg args: Any?): Any? {
        val c = shizukuClass ?: return null
        return try {
            val types = args.map { if (it is Int) Int::class.javaPrimitiveType!! else it!!.javaClass }.toTypedArray()
            c.getMethod(name, *types).invoke(null, *args)
        } catch (_: Throwable) { null }
    }

    fun isInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
    } catch (_: Throwable) { false }

    /** The Shizuku service is running and PACT can talk to it. */
    fun isRunning(): Boolean = (call("pingBinder") as? Boolean) == true

    /** The user allowed PACT inside the Shizuku app. */
    fun isPermitted(): Boolean = isRunning() && (call("checkSelfPermission") as? Int) == 0

    /** Shows Shizuku's permission prompt. The result is picked up by polling [isPermitted]. */
    fun requestPermission() { call("requestPermission", 4242) }

    class ShellResult(val exitCode: Int, val out: ByteArray) {
        val text: String get() = out.toString(Charsets.UTF_8).trim()
        val ok: Boolean get() = exitCode == 0
    }

    private fun newProcess(cmd: Array<String>): Process? {
        val c = shizukuClass ?: return null
        return try {
            val m = c.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            m.invoke(null, cmd, null, null) as? Process
        } catch (_: Throwable) { null }
    }

    /** Runs `sh -c <command>` as the shell user. Never call on the main thread. */
    fun exec(command: String, timeoutMs: Long = 5000): ShellResult? {
        if (!isPermitted()) return null
        val f = io.submit(Callable {
            val p = newProcess(arrayOf("sh", "-c", command)) ?: return@Callable null
            val bos = ByteArrayOutputStream()
            p.inputStream.use { it.copyTo(bos) }
            val code = try { p.waitFor() } catch (_: Throwable) { -1 }
            ShellResult(code, bos.toByteArray())
        })
        return try { f.get(timeoutMs, TimeUnit.MILLISECONDS) } catch (_: Throwable) { f.cancel(true); null }
    }

    private fun safePkg(pkg: String) = PKG_REGEX.matches(pkg)

    /** Stronger than going Home: stops the app (and its audio) completely. */
    fun forceStop(pkg: String): Boolean {
        if (!safePkg(pkg)) return false
        return exec("am force-stop $pkg")?.ok == true
    }

    /** Lets PACT re-enable its own accessibility service. Returns true when the permission is now held. */
    fun grantSecureSettings(ctx: Context): Boolean {
        exec("pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS")
        return AccessibilityGuardian.canSelfEnable(ctx)
    }

    /** Asks Android not to kill PACT in the background (helps on HyperOS). */
    fun hardenBackground(ctx: Context): Boolean {
        val p = ctx.packageName
        val r = exec(
            "cmd deviceidle whitelist +$p; appops set $p RUN_IN_BACKGROUND allow; " +
                "appops set $p RUN_ANY_IN_BACKGROUND allow; am set-standby-bucket $p active", 8000
        )
        return r != null
    }

    /** Focused app package according to the window manager, or null. Independent of accessibility events. */
    fun focusedPackage(): String? {
        val r = exec("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'", 3000) ?: return null
        val m = Regex("""\s([A-Za-z0-9_.]+)/[A-Za-z0-9_.$]+""").findAll(r.text).lastOrNull() ?: return null
        return m.groupValues[1]
    }

    /** Fallback screenshot (shell `screencap`), downscaled. Secure windows still come out black. */
    fun screencap(): Bitmap? {
        val r = exec("screencap -p", 6000) ?: return null
        if (!r.ok || r.out.size < 1000) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = 2; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return try { BitmapFactory.decodeByteArray(r.out, 0, r.out.size, opts) } catch (_: Throwable) { null }
    }
}
