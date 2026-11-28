package com.pact.app.auth

import android.content.Context
import com.pact.app.BuildConfig
import com.pact.app.data.PactPrefs
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.json.JSONObject

/**
 * Accounts. PACT's blocking never depends on this. Two modes:
 *  - Cloud (Firebase Authentication via its REST API) when FIREBASE_API_KEY was set at build time:
 *    email+password, password-reset e-mail, Google sign-in, cloud backup.
 *  - Offline (default): a device-only account. It does not sync or e-mail anything.
 */
object AuthManager {
    val cloudConfigured: Boolean get() = BuildConfig.FIREBASE_API_KEY.isNotBlank() && BuildConfig.FIREBASE_PROJECT_ID.isNotBlank()
    val googleConfigured: Boolean get() = cloudConfigured && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    private const val IDT = "https://identitytoolkit.googleapis.com/v1/accounts"

    private fun friendly(raw: String): String = when {
        raw.startsWith("EMAIL_EXISTS") -> "An account with this email already exists. Try signing in."
        raw.startsWith("EMAIL_NOT_FOUND") || raw.startsWith("INVALID_LOGIN_CREDENTIALS") ||
            raw.startsWith("INVALID_PASSWORD") -> "Wrong email or password."
        raw.startsWith("WEAK_PASSWORD") -> "Password is too weak (use at least 6 characters)."
        raw.startsWith("INVALID_EMAIL") -> "That email address is not valid."
        raw.startsWith("TOO_MANY_ATTEMPTS") -> "Too many attempts. Wait a few minutes and try again."
        raw.startsWith("USER_DISABLED") -> "This account has been disabled."
        raw.startsWith("OPERATION_NOT_ALLOWED") -> "This sign-in method is not enabled in your Firebase project."
        else -> "Sign-in failed ($raw)."
    }

    private fun errorOf(res: HttpResult): String =
        try { friendly(JSONObject(res.body).getJSONObject("error").getString("message")) }
        catch (_: Exception) { "Server error (${res.code})." }

    private fun saveSession(prefs: PactPrefs, j: JSONObject, fallbackEmail: String) {
        prefs.sessionEmail = j.optString("email", fallbackEmail).ifBlank { fallbackEmail }
        prefs.sessionUid = j.optString("localId")
        prefs.sessionIdToken = j.optString("idToken")
        prefs.sessionRefreshToken = j.optString("refreshToken")
        prefs.sessionExpiresAt = System.currentTimeMillis() + j.optString("expiresIn", "3600").toLong() * 1000L - 60_000L
        prefs.sessionLocalOnly = false
    }

    private fun validEmail(e: String) = android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()

    // ---------------------------------------------------------------- register / sign in
    suspend fun register(ctx: Context, email: String, password: String): Result<Unit> {
        val prefs = PactPrefs.get(ctx)
        val e = email.trim()
        if (!validEmail(e)) return Result.failure(Exception("That email address is not valid."))
        if (password.length < 6) return Result.failure(Exception("Password must be at least 6 characters."))
        if (!cloudConfigured) return registerLocal(prefs, e, password)
        return try {
            val body = JSONObject().put("email", e).put("password", password).put("returnSecureToken", true).toString()
            val res = Http.request("$IDT:signUp?key=${BuildConfig.FIREBASE_API_KEY}", "POST", body)
            if (res.code != 200) Result.failure(Exception(errorOf(res)))
            else { saveSession(prefs, JSONObject(res.body), e); Result.success(Unit) }
        } catch (ex: Exception) { Result.failure(Exception("No internet connection. Try again when online.")) }
    }

    suspend fun signIn(ctx: Context, email: String, password: String): Result<Unit> {
        val prefs = PactPrefs.get(ctx)
        val e = email.trim()
        if (!validEmail(e)) return Result.failure(Exception("That email address is not valid."))
        if (!cloudConfigured) return signInLocal(prefs, e, password)
        return try {
            val body = JSONObject().put("email", e).put("password", password).put("returnSecureToken", true).toString()
            val res = Http.request("$IDT:signInWithPassword?key=${BuildConfig.FIREBASE_API_KEY}", "POST", body)
            if (res.code != 200) Result.failure(Exception(errorOf(res)))
            else { saveSession(prefs, JSONObject(res.body), e); Result.success(Unit) }
        } catch (ex: Exception) { Result.failure(Exception("No internet connection. Try again when online.")) }
    }

    suspend fun signInWithGoogleIdToken(ctx: Context, googleIdToken: String): Result<Unit> {
        if (!googleConfigured) return Result.failure(Exception("Google sign-in is not configured in this build."))
        val prefs = PactPrefs.get(ctx)
        return try {
            val body = JSONObject()
                .put("postBody", "id_token=$googleIdToken&providerId=google.com")
                .put("requestUri", "http://localhost")
                .put("returnIdpCredential", true)
                .put("returnSecureToken", true).toString()
            val res = Http.request("$IDT:signInWithIdp?key=${BuildConfig.FIREBASE_API_KEY}", "POST", body)
            if (res.code != 200) Result.failure(Exception(errorOf(res)))
            else { saveSession(prefs, JSONObject(res.body), ""); Result.success(Unit) }
        } catch (ex: Exception) { Result.failure(Exception("No internet connection. Try again when online.")) }
    }

    suspend fun sendPasswordReset(email: String): Result<String> {
        val e = email.trim()
        if (!validEmail(e)) return Result.failure(Exception("That email address is not valid."))
        if (!cloudConfigured) return Result.failure(Exception(
            "Password reset needs the cloud account service, which is not set up in this build. " +
                "Your PACT protection does not need an account. See the README (\"Optional: cloud accounts\")."))
        return try {
            val body = JSONObject().put("requestType", "PASSWORD_RESET").put("email", e).toString()
            val res = Http.request("$IDT:sendOobCode?key=${BuildConfig.FIREBASE_API_KEY}", "POST", body)
            if (res.code != 200) Result.failure(Exception(errorOf(res)))
            else Result.success("If an account exists for $e, a reset link has been sent. Check your inbox and spam folder.")
        } catch (ex: Exception) { Result.failure(Exception("No internet connection. Try again when online.")) }
    }

    fun signOut(ctx: Context) { PactPrefs.get(ctx).clearSession() }

    /** A valid Firebase ID token (refreshing it if needed), or null. */
    suspend fun validIdToken(ctx: Context): String? {
        val prefs = PactPrefs.get(ctx)
        if (prefs.sessionLocalOnly || prefs.sessionIdToken.isEmpty() || !cloudConfigured) return null
        if (System.currentTimeMillis() < prefs.sessionExpiresAt) return prefs.sessionIdToken
        return try {
            val body = "grant_type=refresh_token&refresh_token=" + java.net.URLEncoder.encode(prefs.sessionRefreshToken, "UTF-8")
            val res = Http.request(
                "https://securetoken.googleapis.com/v1/token?key=${BuildConfig.FIREBASE_API_KEY}", "POST", body,
                contentType = "application/x-www-form-urlencoded"
            )
            if (res.code != 200) return null
            val j = JSONObject(res.body)
            prefs.sessionIdToken = j.getString("id_token")
            prefs.sessionRefreshToken = j.getString("refresh_token")
            prefs.sessionExpiresAt = System.currentTimeMillis() + j.optString("expires_in", "3600").toLong() * 1000L - 60_000L
            prefs.sessionIdToken
        } catch (_: Exception) { null }
    }

    // ---------------------------------------------------------------- offline (device-only) account
    private fun hash(password: String, salt: ByteArray): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, 60_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun registerLocal(prefs: PactPrefs, email: String, password: String): Result<Unit> {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.localSalt = salt.joinToString("") { "%02x".format(it) }
        prefs.localHash = hash(password, salt)
        prefs.localEmail = email
        prefs.sessionEmail = email
        prefs.sessionLocalOnly = true
        prefs.sessionUid = ""
        prefs.sessionIdToken = ""
        prefs.sessionRefreshToken = ""
        return Result.success(Unit)
    }

    private fun signInLocal(prefs: PactPrefs, email: String, password: String): Result<Unit> {
        if (prefs.localHash.isEmpty() || prefs.localEmail != email) return Result.failure(Exception("No offline account with this email exists on this device. Create one first."))
        val saltHex = prefs.localSalt
        val salt = ByteArray(saltHex.length / 2) { saltHex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val ok = MessageDigest.isEqual(hash(password, salt).toByteArray(), prefs.localHash.toByteArray())
        if (!ok) return Result.failure(Exception("Wrong email or password."))
        prefs.sessionEmail = email
        prefs.sessionLocalOnly = true
        return Result.success(Unit)
    }
}
