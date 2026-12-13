package com.razmera.locator.data

import com.razmera.locator.BuildConfig
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/** Firestore over REST, same project and document shape as the WebView release. */
class SyncClient {
    // Values live outside the repo: see app/build.gradle.kts and README.
    private val apiKey = BuildConfig.FIREBASE_API_KEY
    private val project = BuildConfig.FIREBASE_PROJECT
    private var idToken: String? = null
    private var tokenExpiresAt: Long = 0

    data class Remote(val payload: String?, val rev: Int, val updatedAt: Long)

    private fun signIn(): String {
        val now = System.currentTimeMillis()
        idToken?.let { if (tokenExpiresAt > now + 60_000) return it }
        val conn = URL("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$apiKey").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        OutputStreamWriter(conn.outputStream).use { it.write("""{"returnSecureToken":true}""") }
        val text = conn.inputStream.bufferedReader().readText()
        val json = JSONObject(text)
        val token = json.optString("idToken")
        if (token.isEmpty()) throw IllegalStateException("تعذّر الدخول على Firebase")
        idToken = token
        tokenExpiresAt = now + (json.optLong("expiresIn", 3600) * 1000)
        return token
    }

    private fun docUrl(code: String) =
        "https://firestore.googleapis.com/v1/projects/$project/databases/(default)/documents/stores/$code"

    fun pull(code: String): Remote? {
        val conn = URL(docUrl(code)).openConnection() as HttpURLConnection
        conn.setRequestProperty("Authorization", "Bearer ${signIn()}")
        if (conn.responseCode == 404) return null
        if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
        val root = JSONObject(conn.inputStream.bufferedReader().readText())
        val fields = root.optJSONObject("fields") ?: JSONObject()
        val payload = fields.optJSONObject("payload")?.optString("stringValue")?.ifEmpty { null }
        val rev = fields.optJSONObject("rev")?.optString("integerValue")?.toIntOrNull() ?: 0
        val updatedAt = fields.optJSONObject("updatedAt")?.optString("integerValue")?.toLongOrNull() ?: 0L
        return Remote(payload, rev, updatedAt)
    }

    fun push(code: String, payload: String, rev: Int, device: String) {
        val body = JSONObject().put(
            "fields", JSONObject()
                .put("payload", JSONObject().put("stringValue", payload))
                .put("rev", JSONObject().put("integerValue", rev.toString()))
                .put("updatedAt", JSONObject().put("integerValue", System.currentTimeMillis().toString()))
                .put("device", JSONObject().put("stringValue", device))
        ).toString()
        val mask = "updateMask.fieldPaths=payload&updateMask.fieldPaths=rev&updateMask.fieldPaths=updatedAt&updateMask.fieldPaths=device"
        val conn = URL(docUrl(code) + "?" + mask).openConnection() as HttpURLConnection
        conn.requestMethod = "PATCH"
        conn.setRequestProperty("Authorization", "Bearer ${signIn()}")
        conn.setRequestProperty("Content-Type", "application/json")
        conn.doOutput = true
        OutputStreamWriter(conn.outputStream).use { it.write(body) }
        if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
    }
}
