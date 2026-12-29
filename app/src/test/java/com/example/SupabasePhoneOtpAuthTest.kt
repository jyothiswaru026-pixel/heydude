package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppResult
import com.example.data.model.UserSession
import com.example.data.security.SessionStore
import com.example.data.supabase.MessagingRepository
import com.example.data.supabase.SupabaseAuthRepository
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseStorageRepository
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SupabasePhoneOtpAuthTest {

    private lateinit var sessionStore: SessionStore

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val testBaseUrl = "https://unit-test.supabase.co"
    private val testAnonKey = "test-anon-publishable-key"

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        sessionStore = SessionStore(context)
        sessionStore.clear()
    }

    private fun buildClient(handler: (Request, String) -> Response): SupabaseClient {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val bodyStr = Buffer().also { buf -> req.body?.writeTo(buf) }.readUtf8()
            handler(req, bodyStr)
        }
        val okHttp = OkHttpClient.Builder().addInterceptor(interceptor).build()
        return SupabaseClient(
            sessionStore = sessionStore,
            baseUrlProvider = { testBaseUrl },
            anonKeyProvider = { testAnonKey },
            isConfiguredProvider = { true },
            http = okHttp
        )
    }

    private fun jsonResponse(req: Request, code: Int, json: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(json.toResponseBody(jsonType))
            .build()

    @Test
    fun `sendPhoneOtp posts exact payload and never creates a session`() = runTest {
        var capturedPath = ""
        var capturedApiKey = ""
        var capturedBody = JSONObject()

        val client = buildClient { req, body ->
            capturedPath = req.url.encodedPath
            capturedApiKey = req.header("apikey").orEmpty()
            capturedBody = JSONObject(body)
            jsonResponse(req, 200, "{}")
        }
        val auth = SupabaseAuthRepository(client)

        val result = auth.sendPhoneOtp("+919876543210")

        assertTrue(result is AppResult.Success)
        assertEquals("/auth/v1/otp", capturedPath)
        assertEquals(testAnonKey, capturedApiKey)
        assertEquals("+919876543210", capturedBody.getString("phone"))
        assertEquals("sms", capturedBody.getString("channel"))
        assertTrue(capturedBody.getBoolean("create_user"))
        assertNull("Session must NOT exist before OTP verification", client.currentSession())
    }

    @Test
    fun `verifyPhoneOtp sends type sms and normalizes E164 phone`() = runTest {
        var capturedPath = ""
        var capturedBody = JSONObject()

        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        val client = buildClient { req, body ->
            capturedPath = req.url.encodedPath
            capturedBody = JSONObject(body)
            jsonResponse(
                req,
                200,
                """
                {
                  "access_token": "acc_123",
                  "refresh_token": "ref_456",
                  "expires_in": 3600,
                  "expires_at": $futureExp,
                  "user": { "id": "user-uuid-1", "phone": "919876543210" }
                }
                """.trimIndent()
            )
        }
        val auth = SupabaseAuthRepository(client)

        val result = auth.verifyPhoneOtp("+919876543210", "123456")

        assertTrue(result is AppResult.Success)
        assertEquals("/auth/v1/verify", capturedPath)
        assertEquals("+919876543210", capturedBody.getString("phone"))
        assertEquals("123456", capturedBody.getString("token"))
        assertEquals("sms", capturedBody.getString("type"))

        val session = (result as AppResult.Success).data
        assertEquals("user-uuid-1", session.userId)
        assertEquals("+919876543210", session.phone)
        assertEquals("acc_123", client.currentSession()?.accessToken)
    }

    @Test
    fun `verifyPhoneOtp rejects short code without calling server`() = runTest {
        var serverCalled = false
        val client = buildClient { req, _ ->
            serverCalled = true
            jsonResponse(req, 200, "{}")
        }
        val auth = SupabaseAuthRepository(client)

        val result = auth.verifyPhoneOtp("+919876543210", "123")

        assertTrue(result is AppResult.Error)
        assertTrue(!serverCalled)
        assertNull(client.currentSession())
    }

    @Test
    fun `expired OTP returns clear error and leaves no session`() = runTest {
        val client = buildClient { req, _ ->
            jsonResponse(
                req,
                403,
                """{"code":403,"error_code":"otp_expired","msg":"Token has expired or is invalid"}"""
            )
        }
        val auth = SupabaseAuthRepository(client)

        val result = auth.verifyPhoneOtp("+919876543210", "000000")

        assertTrue(result is AppResult.Error)
        val msg = (result as AppResult.Error).message.lowercase()
        assertTrue("Expected clear invalid/expired message, got: $msg", msg.contains("invalid") || msg.contains("expired"))
        assertNull(client.currentSession())
    }

    @Test
    fun `invalid OTP returns clear error and leaves no session`() = runTest {
        val client = buildClient { req, _ ->
            jsonResponse(
                req,
                400,
                """{"code":400,"error_code":"invalid_credentials","msg":"Invalid token"}"""
            )
        }
        val auth = SupabaseAuthRepository(client)

        val result = auth.verifyPhoneOtp("+919876543210", "654321")

        assertTrue(result is AppResult.Error)
        assertTrue((result as AppResult.Error).message.contains("Invalid token", ignoreCase = true))
        assertNull(client.currentSession())
    }

    @Test
    fun `twilio 572006 error preserves actual Supabase message with test number guidance`() = runTest {
        val client = buildClient { req, _ ->
            jsonResponse(
                req,
                422,
                """{"code":422,"error_code":"sms_send_failed","msg":"Error sending confirmation otp to provider: Invalid template name. Trial accounts can only use predefined SMS templates. (572006)"}"""
            )
        }
        val auth = SupabaseAuthRepository(client)

        val result = auth.sendPhoneOtp("+919876543210")

        assertTrue(result is AppResult.Error)
        val msg = (result as AppResult.Error).message
        assertTrue(msg.contains("572006"))
        assertTrue(msg.contains("Invalid template name", ignoreCase = true))
        assertTrue(msg.contains("Test Phone Numbers", ignoreCase = true))
        assertTrue(msg.contains("no + or spaces", ignoreCase = true))
    }

    @Test
    fun `normalizePhoneE164 formats India numbers cleanly without spaces or duplicate plus`() {
        val client = buildClient { req, _ -> jsonResponse(req, 200, "{}") }
        assertEquals("+919876543210", client.normalizePhoneE164("919876543210"))
        assertEquals("+919876543210", client.normalizePhoneE164("+91 98765 43210"))
        assertEquals("+919876543210", com.example.util.ContactUtils.normalizeToE164("98765 43210", "+91"))
        assertEquals("+919876543210", com.example.util.ContactUtils.normalizeToE164("09876543210", "+91"))
        assertEquals("+919876543210", com.example.util.ContactUtils.normalizeToE164("+91 98765-43210", "+91"))
    }

    @Test
    fun `network failure returns clear message without crashing`() = runTest {
        val client = buildClient { _, _ -> throw IOException("No route to host") }
        val auth = SupabaseAuthRepository(client)

        val result = auth.sendPhoneOtp("+919876543210")

        assertTrue(result is AppResult.Error)
        assertTrue((result as AppResult.Error).message.contains("network", ignoreCase = true))
    }

    @Test
    fun `validateSession refreshes expired token and fetches authoritative user`() = runTest {
        val calls = mutableListOf<String>()
        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        val client = buildClient { req, _ ->
            calls.add(req.url.encodedPath)
            when (req.url.encodedPath) {
                "/auth/v1/token" -> jsonResponse(
                    req,
                    200,
                    """
                    {
                      "access_token": "acc_new",
                      "refresh_token": "ref_new",
                      "expires_in": 3600,
                      "expires_at": $futureExp,
                      "user": { "id": "user-uuid-1", "phone": "919876543210" }
                    }
                    """.trimIndent()
                )
                "/auth/v1/user" -> {
                    assertEquals("Bearer acc_new", req.header("Authorization"))
                    jsonResponse(req, 200, """{"id":"user-uuid-1","phone":"919876543210"}""")
                }
                else -> jsonResponse(req, 404, "{}")
            }
        }
        client.setSession(UserSession("acc_old", "ref_old", 10L, "user-uuid-1", ""))
        val auth = SupabaseAuthRepository(client)

        val res = auth.validateSession()

        assertTrue(res is AppResult.Success)
        assertEquals(listOf("/auth/v1/token", "/auth/v1/user"), calls)
        assertEquals("acc_new", (res as AppResult.Success).data.accessToken)
        assertEquals("+919876543210", res.data.phone)
    }

    @Test
    fun `transient network failure during refresh preserves cached session`() = runTest {
        val client = buildClient { _, _ -> throw IOException("offline") }
        val expiredSession = UserSession("acc_old", "ref_old", 10L, "user-uuid-1", "+919876543210")
        client.setSession(expiredSession)
        val auth = SupabaseAuthRepository(client)

        val res = auth.validateSession()

        assertTrue(res is AppResult.Error)
        assertNotNull("Cached session must survive transient offline refresh", client.currentSession())
        assertEquals("ref_old", client.currentSession()?.refreshToken)
    }

    @Test
    fun `profile check and upsert match exact public profiles schema with on_conflict id`() = runTest {
        var profileExists = false
        var lastAuthHeader = ""
        var capturedSelect = ""
        var capturedPrefer = ""
        var capturedOnConflict = ""
        var capturedBody = JSONObject()

        val client = buildClient { req, body ->
            lastAuthHeader = req.header("Authorization").orEmpty()
            when {
                req.method == "GET" && req.url.encodedPath == "/rest/v1/profiles" -> {
                    capturedSelect = req.url.queryParameter("select").orEmpty()
                    if (profileExists) {
                        jsonResponse(
                            req,
                            200,
                            """[{"id":"u1","username":"hema","full_name":"Dokku Hema","avatar_url":"https://cdn.example.com/a.jpg","about":"Hey!","created_at":"2026-01-01T00:00:00Z"}]"""
                        )
                    } else {
                        jsonResponse(req, 200, "[]")
                    }
                }
                req.method == "POST" && req.url.encodedPath == "/rest/v1/profiles" -> {
                    capturedPrefer = req.header("Prefer").orEmpty()
                    capturedOnConflict = req.url.queryParameter("on_conflict").orEmpty()
                    capturedBody = JSONObject(body)
                    profileExists = true
                    jsonResponse(
                        req,
                        201,
                        """[{"id":"u1","username":"hema","full_name":"Dokku Hema","avatar_url":"https://cdn.example.com/a.jpg","about":"Hey!","created_at":"2026-01-01T00:00:00Z"}]"""
                    )
                }
                else -> jsonResponse(req, 404, "{}")
            }
        }
        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        client.setSession(UserSession("acc_valid", "ref_valid", futureExp, "u1", "+919876543210"))
        val repo = MessagingRepository(client, SupabaseStorageRepository(client))

        val firstCheck = repo.getMyProfile("u1")
        assertTrue(firstCheck is AppResult.Success && firstCheck.data == null)
        assertEquals("id,username,full_name,avatar_url,about,created_at", capturedSelect)

        val upsert = repo.upsertMyProfile("u1", "Dokku Hema", "Hema", "Hey!", "https://cdn.example.com/a.jpg")
        assertTrue(upsert is AppResult.Success && upsert.data.profileCompleted)
        assertEquals("Bearer acc_valid", lastAuthHeader)
        assertEquals("id", capturedOnConflict)
        assertEquals("resolution=merge-duplicates,return=representation", capturedPrefer)
        assertEquals("u1", capturedBody.getString("id"))
        assertEquals("hema", capturedBody.getString("username"))
        assertEquals("Dokku Hema", capturedBody.getString("full_name"))
        assertEquals("Hey!", capturedBody.getString("about"))
        assertEquals("https://cdn.example.com/a.jpg", capturedBody.getString("avatar_url"))
        assertTrue(!capturedBody.has("phone_e164"))
        assertTrue(!capturedBody.has("phone_hash"))
        assertTrue(!capturedBody.has("avatar_path"))
        assertTrue(!capturedBody.has("profile_completed"))

        val secondCheck = repo.getMyProfile("u1")
        assertTrue(secondCheck is AppResult.Success && secondCheck.data?.fullName == "Dokku Hema")
        assertEquals("https://cdn.example.com/a.jpg", (secondCheck as AppResult.Success).data?.avatarSignedUrl)
    }

    @Test
    fun `getUser fetches authoritative UUID from auth user endpoint`() = runTest {
        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        val client = buildClient { req, _ ->
            if (req.method == "GET" && req.url.encodedPath == "/auth/v1/user") {
                jsonResponse(req, 200, """{"id":"auth-uuid-999","phone":"919876543210"}""")
            } else {
                jsonResponse(req, 404, "{}")
            }
        }
        client.setSession(UserSession("acc_valid", "ref_valid", futureExp, "stale-id", ""))
        val auth = SupabaseAuthRepository(client)

        val userRes = auth.getUser()

        assertTrue(userRes is AppResult.Success)
        assertEquals("auth-uuid-999", (userRes as AppResult.Success).data.userId)
        assertEquals("+919876543210", userRes.data.phone)
    }

    @Test
    fun `duplicate username 23505 returns clear uniqueness error`() = runTest {
        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        val client = buildClient { req, _ ->
            jsonResponse(
                req,
                409,
                """{"code":"23505","details":"Key (username)=(hema) already exists.","hint":null,"message":"duplicate key value violates unique constraint \"profiles_username_key\""}"""
            )
        }
        client.setSession(UserSession("acc_valid", "ref_valid", futureExp, "u1", "+919876543210"))
        val repo = MessagingRepository(client, SupabaseStorageRepository(client))

        val res = repo.upsertMyProfile("u1", "Dokku Hema", "hema", "Hi!")

        assertTrue(res is AppResult.Error)
        assertTrue((res as AppResult.Error).message.contains("username is already taken", ignoreCase = true))
    }

    @Test
    fun `rls policy denial 42501 returns clear permission error`() = runTest {
        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        val client = buildClient { req, _ ->
            jsonResponse(
                req,
                403,
                """{"code":"42501","details":null,"hint":null,"message":"new row violates row-level security policy for table \"profiles\""}"""
            )
        }
        client.setSession(UserSession("acc_valid", "ref_valid", futureExp, "u1", "+919876543210"))
        val repo = MessagingRepository(client, SupabaseStorageRepository(client))

        val res = repo.upsertMyProfile("u1", "Dokku Hema", "hema_new", "Hi!")

        assertTrue(res is AppResult.Error)
        val msg = (res as AppResult.Error).message
        assertTrue(msg.contains("RLS", ignoreCase = true))
        assertTrue(msg.contains("auth.uid() = id", ignoreCase = true))
    }

    @Test
    fun `empty upsert representation returns meaningful RLS warning`() = runTest {
        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        val client = buildClient { req, _ ->
            jsonResponse(req, 200, "[]")
        }
        client.setSession(UserSession("acc_valid", "ref_valid", futureExp, "u1", "+919876543210"))
        val repo = MessagingRepository(client, SupabaseStorageRepository(client))

        val res = repo.upsertMyProfile("u1", "Dokku Hema", "hema_new", "Hi!")

        assertTrue(res is AppResult.Error)
        assertTrue((res as AppResult.Error).message.contains("RLS", ignoreCase = true))
    }

    @Test
    fun `upsert updates existing profile row without wiping avatar_url when omitted`() = runTest {
        var storedAbout = "Old about"
        var storedAvatar = "https://cdn.example.com/keep.jpg"
        var lastBody = JSONObject()
        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        val client = buildClient { req, body ->
            lastBody = JSONObject(body)
            storedAbout = lastBody.getString("about")
            jsonResponse(
                req,
                200,
                """[{"id":"u1","username":"hema_updated","full_name":"Dokku Hema","avatar_url":"$storedAvatar","about":"$storedAbout","created_at":"2026-01-01T00:00:00Z"}]"""
            )
        }
        client.setSession(UserSession("acc_valid", "ref_valid", futureExp, "u1", "+919876543210"))
        val repo = MessagingRepository(client, SupabaseStorageRepository(client))

        val res = repo.upsertMyProfile("u1", "Dokku Hema", "hema_updated", "New about", avatarUrl = null)

        assertTrue(res is AppResult.Success)
        assertTrue(!lastBody.has("avatar_url"))
        assertEquals("New about", (res as AppResult.Success).data.about)
        assertEquals("https://cdn.example.com/keep.jpg", res.data.avatarSignedUrl)
    }

    @Test
    fun `signOut calls logout endpoint and clears cached session`() = runTest {
        var logoutCalled = false
        val futureExp = (System.currentTimeMillis() / 1000L) + 3600L
        val client = buildClient { req, _ ->
            if (req.url.encodedPath == "/auth/v1/logout") logoutCalled = true
            jsonResponse(req, 204, "")
        }
        client.setSession(UserSession("acc_valid", "ref_valid", futureExp, "u1", "+919876543210"))
        val auth = SupabaseAuthRepository(client)

        val res = auth.signOut()

        assertTrue(res is AppResult.Success)
        assertTrue(logoutCalled)
        assertNull(client.currentSession())
    }
}
