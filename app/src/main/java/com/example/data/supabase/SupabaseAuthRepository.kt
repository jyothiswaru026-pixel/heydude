package com.example.data.supabase

import com.example.data.model.AppResult
import com.example.data.model.UserSession
import org.json.JSONObject

class SupabaseAuthRepository(private val client: SupabaseClient) {

    fun getCachedSession(): UserSession? = client.currentSession()

    /**
     * Requests a REAL SMS OTP via Supabase Auth (/auth/v1/otp).
     * Never bypasses authentication or creates a session here.
     */
    suspend fun sendPhoneOtp(e164Phone: String): AppResult<Unit> {
        if (!e164Phone.startsWith("+") || e164Phone.length < 8) {
            return AppResult.Error("Please enter a valid phone number with country code.")
        }
        val payload = JSONObject().apply {
            put("phone", e164Phone)
            put("channel", "sms")
            put("create_user", true)
        }.toString()

        return when (val result = client.request(
            method = "POST",
            path = "/auth/v1/otp",
            bodyJson = payload,
            requireAuth = false
        )) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> result
        }
    }

    /**
     * Verifies the 6-digit SMS OTP via Supabase Auth (/auth/v1/verify).
     * Only creates a session when Supabase validates the token and returns access + refresh tokens.
     */
    suspend fun verifyPhoneOtp(e164Phone: String, token: String): AppResult<UserSession> {
        val cleanToken = token.filter { it.isDigit() }
        if (cleanToken.length != 6) {
            return AppResult.Error("Enter the 6-digit verification code from your SMS.")
        }
        val payload = JSONObject().apply {
            put("phone", e164Phone)
            put("token", cleanToken)
            put("type", "sms")
        }.toString()

        return when (val result = client.request(
            method = "POST",
            path = "/auth/v1/verify",
            bodyJson = payload,
            requireAuth = false
        )) {
            is AppResult.Success -> {
                val json = client.parseJsonObject(result.data)
                val session = json?.let { client.parseSession(it) }
                if (session != null) {
                    client.setSession(session)
                    AppResult.Success(session)
                } else {
                    AppResult.Error("Verification succeeded without a valid session. Check Supabase Auth configuration.")
                }
            }
            is AppResult.Error -> result
        }
    }

    /**
     * Fetches the currently authenticated user directly from Supabase Auth (GET /auth/v1/user),
     * equivalent to supabase.auth.getUser(), and updates the persisted session with the authoritative UUID and phone.
     */
    suspend fun getUser(): AppResult<UserSession> = validateSession()

    /**
     * Validates an existing stored session directly with Supabase (/auth/v1/user)
     * and refreshes the authoritative user id & normalized E.164 phone number.
     */
    suspend fun validateSession(): AppResult<UserSession> {
        val session = client.ensureValidSession()
            ?: return AppResult.Error("No active session", 401)
        return when (val result = client.request("GET", "/auth/v1/user", requireAuth = true)) {
            is AppResult.Success -> {
                val active = client.currentSession() ?: session
                val userObj = client.parseJsonObject(result.data)
                val freshId = userObj?.optString("id", "").orEmpty().trim()
                if (freshId.isBlank()) {
                    return AppResult.Error("Authenticated user ID could not be retrieved from Supabase.")
                }
                val freshPhone = client.normalizePhoneE164(userObj?.optString("phone", "").orEmpty()).ifBlank { active.phone }
                val updated = active.copy(userId = freshId, phone = freshPhone).also { client.setSession(it) }
                AppResult.Success(updated)
            }
            is AppResult.Error -> {
                if (result.code == 401 || result.code == 403) {
                    client.setSession(null)
                }
                result
            }
        }
    }

    suspend fun signOut(): AppResult<Unit> {
        val result = client.request("POST", "/auth/v1/logout", bodyJson = "{}", requireAuth = true)
        client.setSession(null)
        return when (result) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> AppResult.Success(Unit) // Local session is cleared securely either way
        }
    }
}
