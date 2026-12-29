package com.example.data.supabase

import com.example.data.config.SupabaseConfig
import com.example.data.model.AppResult
import com.example.data.model.UserSession
import com.example.data.security.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class SupabaseClient(
    private val sessionStore: SessionStore,
    private val baseUrlProvider: () -> String = { SupabaseConfig.url },
    private val anonKeyProvider: () -> String = { SupabaseConfig.anonKey },
    private val isConfiguredProvider: () -> Boolean = { SupabaseConfig.isConfigured },
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val refreshMutex = Mutex()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var cachedSession: UserSession? = sessionStore.loadSession()

    var onSessionExpired: (() -> Unit)? = null

    fun currentSession(): UserSession? = cachedSession

    fun setSession(session: UserSession?) {
        cachedSession = session
        if (session != null) {
            sessionStore.saveSession(session)
        } else {
            sessionStore.clear()
        }
    }

    suspend fun ensureValidSession(): UserSession? {
        val current = cachedSession ?: return null
        if (!current.isExpired()) return current
        return refreshSession(current.refreshToken)
    }

    suspend fun refreshSession(refreshToken: String): UserSession? = refreshMutex.withLock {
        val current = cachedSession
        if (current != null && !current.isExpired()) return@withLock current
        if (!isConfiguredProvider()) return@withLock null

        return@withLock withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject().put("refresh_token", refreshToken).toString()
                val req = Request.Builder()
                    .url("${baseUrlProvider()}/auth/v1/token?grant_type=refresh_token")
                    .header("apikey", anonKeyProvider())
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (resp.code == 400 || resp.code == 401 || resp.code == 403) {
                            setSession(null)
                            onSessionExpired?.invoke()
                        }
                        return@withContext null
                    }
                    val body = JSONObject(resp.body?.string().orEmpty())
                    val parsed = parseSession(body) ?: return@withContext null
                    setSession(parsed)
                    parsed
                }
            } catch (_: IOException) {
                // Keep cached session on transient network errors so returning users can retry.
                null
            } catch (_: Exception) {
                null
            }
        }
    }

    fun normalizePhoneE164(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val digits = trimmed.filter { it.isDigit() }
        return if (digits.isEmpty()) "" else "+$digits"
    }

    fun parseSession(json: JSONObject): UserSession? {
        val access = json.optString("access_token", "")
        val refresh = json.optString("refresh_token", "")
        if (access.isBlank() || refresh.isBlank()) return null
        val expiresIn = json.optLong("expires_in", 3600L)
        val expiresAt = json.optLong("expires_at", (System.currentTimeMillis() / 1000L) + expiresIn)
        val user = json.optJSONObject("user")
        val userId = user?.optString("id", "").orEmpty()
        val phone = normalizePhoneE164(user?.optString("phone", "").orEmpty())
        if (userId.isBlank()) return null
        return UserSession(access, refresh, expiresAt, userId, phone)
    }

    suspend fun request(
        method: String,
        path: String,
        bodyJson: String? = null,
        rawBody: RequestBody? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        requireAuth: Boolean = true,
        retryOnAuthFailure: Boolean = true
    ): AppResult<String> = withContext(Dispatchers.IO) {
        if (!isConfiguredProvider()) {
            return@withContext AppResult.Error(
                "Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets."
            )
        }
        val session = if (requireAuth) ensureValidSession() else cachedSession
        if (requireAuth && session == null) {
            return@withContext AppResult.Error("Please sign in with your phone number.", 401)
        }

        val reqBody = when {
            rawBody != null -> rawBody
            bodyJson != null -> bodyJson.toRequestBody(jsonMediaType)
            method in listOf("POST", "PUT", "PATCH") -> "{}".toRequestBody(jsonMediaType)
            else -> null
        }

        val builder = Request.Builder()
            .url("${baseUrlProvider()}$path")
            .header("apikey", anonKeyProvider())
        if (session != null) {
            builder.header("Authorization", "Bearer ${session.accessToken}")
        }
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        builder.method(method, reqBody)

        try {
            http.newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.code == 401 && requireAuth && retryOnAuthFailure && session != null) {
                    val refreshed = refreshSession(session.refreshToken)
                    if (refreshed != null) {
                        return@withContext request(
                            method, path, bodyJson, rawBody, extraHeaders,
                            requireAuth = true, retryOnAuthFailure = false
                        )
                    }
                }
                if (resp.isSuccessful) {
                    AppResult.Success(text)
                } else {
                    AppResult.Error(extractFriendlyError(text, resp.code), resp.code)
                }
            }
        } catch (_: SocketTimeoutException) {
            AppResult.Error("Connection timed out. Please check your internet and try again.")
        } catch (_: UnknownHostException) {
            AppResult.Error("Cannot reach the authentication server. Check your internet connection.")
        } catch (_: ConnectException) {
            AppResult.Error("Unable to connect to the server. Please try again.")
        } catch (_: IOException) {
            AppResult.Error("Network unavailable. Check your internet connection and try again.")
        } catch (e: Exception) {
            AppResult.Error(e.message ?: "Unexpected server error.")
        }
    }

    fun parseJsonArray(raw: String): JSONArray = runCatching {
        if (raw.isBlank()) JSONArray() else JSONArray(raw)
    }.getOrDefault(JSONArray())

    fun parseJsonObject(raw: String): JSONObject? = runCatching {
        if (raw.isBlank()) null else JSONObject(raw)
    }.getOrNull()

    private fun extractFriendlyError(body: String, code: Int): String {
        val parsed = parseJsonObject(body)
        val errorCode = parsed?.optString("error_code", "").orEmpty().lowercase()
        val pgCode = parsed?.optString("code", "").orEmpty().uppercase()
        val details = parsed?.optString("details", "").orEmpty()
        val rawMsg = parsed?.optString("msg")
            ?.ifBlank { parsed.optString("message") }
            ?.ifBlank { parsed.optString("error_description") }
            ?.ifBlank { parsed.optString("error") }
            .orEmpty()
        val combined = "$rawMsg $details"

        return when {
            rawMsg.contains("572006") || rawMsg.contains("invalid template name", true) ->
                "$rawMsg — Supabase sent this number to Twilio instead of matching a Test Phone Number. In Supabase Auth → Providers → Phone → Test Phone Numbers and OTPs, save it with no + or spaces (e.g. 91XXXXXXXXXX=123456), click Save, and clear any custom SMS template while using a Twilio trial account."
            pgCode == "23505" || combined.contains("duplicate key", true) || combined.contains("unique constraint", true) ->
                if (combined.contains("username", true)) {
                    "This username is already taken. Please choose a different username."
                } else if (rawMsg.isNotBlank()) {
                    "This value is already in use: $rawMsg"
                } else {
                    "This record already exists."
                }
            pgCode == "42501" || combined.contains("row-level security", true) || combined.contains("violates row-level", true) ->
                "Permission denied by database security policy (RLS). Ensure authenticated users can read, insert, and update their own profile row (auth.uid() = id)."
            pgCode == "23503" || combined.contains("foreign key", true) ->
                "Your authenticated account could not be matched in the database. Please sign in again."
            pgCode == "PGRST204" || pgCode == "42703" ->
                "Profile schema mismatch: $rawMsg"
            pgCode == "PGRST205" || pgCode == "42P01" ->
                "Required database table not found: $rawMsg"
            code == 429 || errorCode.contains("rate_limit") || rawMsg.contains("rate limit", true) ->
                if (rawMsg.isNotBlank()) "Rate limit: $rawMsg"
                else "Too many attempts. Please wait a moment before requesting another code."
            errorCode == "otp_expired" || (rawMsg.contains("expired", true) && rawMsg.contains("invalid", true)) ->
                "Invalid or expired OTP code ($rawMsg). Please check the 6-digit code or request a new one."
            rawMsg.contains("expired", true) ->
                "Expired OTP: $rawMsg"
            errorCode == "invalid_credentials" || (rawMsg.contains("invalid", true) && rawMsg.contains("token", true)) ->
                "Invalid OTP: $rawMsg"
            errorCode == "phone_provider_disabled" || errorCode == "otp_disabled" ||
                rawMsg.contains("phone provider", true) || (rawMsg.contains("sms", true) && rawMsg.contains("disabled", true)) ->
                "Phone SMS authentication is disabled in Supabase: $rawMsg"
            errorCode == "sms_send_failed" ->
                "SMS send failed: $rawMsg"
            errorCode == "validation_failed" && rawMsg.contains("phone", true) ->
                "Invalid phone number: $rawMsg"
            rawMsg.isNotBlank() -> rawMsg
            code == 401 -> "Session expired. Please sign in again."
            code == 403 -> "You do not have permission to perform this action."
            code >= 500 -> "Server temporarily unavailable. Please try again shortly."
            else -> "Request failed (HTTP $code)."
        }
    }
}
