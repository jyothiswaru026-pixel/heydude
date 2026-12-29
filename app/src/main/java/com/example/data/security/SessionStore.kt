package com.example.data.security

import android.content.Context
import com.example.data.model.UserSession
import org.json.JSONObject

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("heydude_secure_session", Context.MODE_PRIVATE)

    fun saveSession(session: UserSession) {
        val json = JSONObject().apply {
            put("accessToken", session.accessToken)
            put("refreshToken", session.refreshToken)
            put("expiresAtEpochSec", session.expiresAtEpochSec)
            put("userId", session.userId)
            put("phone", session.phone)
        }.toString()
        val encrypted = runCatching { KeystoreManager.encrypt(json) }.getOrNull() ?: return
        prefs.edit().putString(KEY_SESSION_BLOB, encrypted).apply()
    }

    fun loadSession(): UserSession? {
        val blob = prefs.getString(KEY_SESSION_BLOB, null) ?: return null
        val jsonStr = KeystoreManager.decrypt(blob) ?: run {
            clear()
            return null
        }
        return runCatching {
            val obj = JSONObject(jsonStr)
            UserSession(
                accessToken = obj.getString("accessToken"),
                refreshToken = obj.getString("refreshToken"),
                expiresAtEpochSec = obj.getLong("expiresAtEpochSec"),
                userId = obj.getString("userId"),
                phone = obj.optString("phone", "")
            )
        }.getOrNull()
    }

    fun clear() {
        prefs.edit().remove(KEY_SESSION_BLOB).apply()
    }

    private companion object {
        const val KEY_SESSION_BLOB = "enc_session_v1"
    }
}
