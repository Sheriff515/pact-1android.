package com.pact.app.auth

import android.content.Context
import com.pact.app.BuildConfig
import com.pact.app.data.CustomDomainEntity
import com.pact.app.data.PactDatabase
import com.pact.app.data.PactPrefs
import com.pact.app.data.ScheduleEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Optional backup of schedules and domain lists to the user's own Firebase project (Firestore REST).
 * Restore only ADDS missing items - it never deletes protection rules.
 */
object CloudBackup {
    private fun docUrl(uid: String) =
        "https://firestore.googleapis.com/v1/projects/${BuildConfig.FIREBASE_PROJECT_ID}/databases/(default)/documents/pactBackups/$uid"

    suspend fun export(ctx: Context): String {
        val db = PactDatabase.get(ctx)
        val prefs = PactPrefs.get(ctx)
        val root = JSONObject()
        root.put("v", 1)
        root.put("exportedAt", System.currentTimeMillis())
        val sch = JSONArray()
        for (s in db.schedules().getAll()) sch.put(
            JSONObject().put("name", s.name).put("days", s.daysMask).put("start", s.startMinute)
                .put("end", s.endMinute).put("allowed", s.allowedPackages).put("enabled", s.enabled)
        )
        root.put("schedules", sch)
        val dom = JSONArray()
        for (d in db.domains().getAll()) dom.put(JSONObject().put("domain", d.domain).put("kind", d.kind))
        root.put("domains", dom)
        root.put("settings", JSONObject().put("dailyReport", prefs.dailyReport).put("upstreamDns", prefs.upstreamDns))
        return root.toString()
    }

    suspend fun backup(ctx: Context): Result<Unit> {
        val prefs = PactPrefs.get(ctx)
        if (!AuthManager.cloudConfigured) return Result.failure(Exception("Cloud backup is not set up in this build."))
        val token = AuthManager.validIdToken(ctx) ?: return Result.failure(Exception("Sign in with a cloud account first."))
        return try {
            val name = "projects/${BuildConfig.FIREBASE_PROJECT_ID}/databases/(default)/documents/pactBackups/${prefs.sessionUid}"
            val fields = JSONObject()
                .put("payload", JSONObject().put("stringValue", export(ctx)))
                .put("updatedAt", JSONObject().put("integerValue", System.currentTimeMillis().toString()))
            val write = JSONObject().put("update", JSONObject().put("name", name).put("fields", fields))
            val body = JSONObject().put("writes", JSONArray().put(write)).toString()
            val url = "https://firestore.googleapis.com/v1/projects/${BuildConfig.FIREBASE_PROJECT_ID}/databases/(default)/documents:commit"
            val res = Http.request(url, "POST", body, mapOf("Authorization" to "Bearer $token"))
            if (res.code in 200..299) { prefs.lastBackupAt = System.currentTimeMillis(); Result.success(Unit) }
            else Result.failure(Exception(
                if (res.code == 403) "Backup was refused by Firestore security rules (see README)." else "Backup failed (${res.code})."))
        } catch (e: Exception) { Result.failure(Exception("No internet connection.")) }
    }

    /** Returns how many items were added. */
    suspend fun restore(ctx: Context): Result<Int> {
        val prefs = PactPrefs.get(ctx)
        if (!AuthManager.cloudConfigured) return Result.failure(Exception("Cloud backup is not set up in this build."))
        val token = AuthManager.validIdToken(ctx) ?: return Result.failure(Exception("Sign in with a cloud account first."))
        return try {
            val res = Http.request(docUrl(prefs.sessionUid), "GET", null, mapOf("Authorization" to "Bearer $token"))
            if (res.code == 404) return Result.failure(Exception("No backup found for this account yet."))
            if (res.code !in 200..299) return Result.failure(Exception("Restore failed (${res.code})."))
            val payload = JSONObject(res.body).getJSONObject("fields").getJSONObject("payload").getString("stringValue")
            Result.success(import(ctx, JSONObject(payload)))
        } catch (e: Exception) { Result.failure(Exception("Restore failed: ${e.message ?: "no connection"}")) }
    }

    private suspend fun import(ctx: Context, root: JSONObject): Int {
        val db = PactDatabase.get(ctx)
        var added = 0
        val existing = db.schedules().getAll()
        val sch = root.optJSONArray("schedules") ?: JSONArray()
        for (i in 0 until sch.length()) {
            val o = sch.getJSONObject(i)
            val dup = existing.any { it.name == o.getString("name") && it.startMinute == o.getInt("start") && it.endMinute == o.getInt("end") && it.daysMask == o.getInt("days") }
            if (!dup) {
                db.schedules().upsert(ScheduleEntity(name = o.getString("name"), daysMask = o.getInt("days"), startMinute = o.getInt("start"),
                    endMinute = o.getInt("end"), allowedPackages = o.optString("allowed"), enabled = o.optBoolean("enabled", true)))
                added++
            }
        }
        val have = db.domains().getAll().map { it.key }.toSet()
        val dom = root.optJSONArray("domains") ?: JSONArray()
        for (i in 0 until dom.length()) {
            val o = dom.getJSONObject(i)
            val key = "${o.getString("kind")}:${o.getString("domain")}"
            if (key !in have) { db.domains().upsert(CustomDomainEntity(key, o.getString("domain"), o.getString("kind"), System.currentTimeMillis())); added++ }
        }
        return added
    }
}
