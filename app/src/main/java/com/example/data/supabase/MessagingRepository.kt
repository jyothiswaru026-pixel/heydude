package com.example.data.supabase

import com.example.data.model.AppResult
import com.example.data.model.CallRecord
import com.example.data.model.ChatMessage
import com.example.data.model.ContactMatch
import com.example.data.model.ConversationSummary
import com.example.data.model.MessageReaction
import com.example.data.model.Profile
import com.example.data.model.StatusItem
import com.example.data.security.KeystoreManager
import com.example.util.TimeUtils
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID

class MessagingRepository(
    private val client: SupabaseClient,
    private val storage: SupabaseStorageRepository
) {
    private val signedUrlCache = mutableMapOf<String, Pair<String, Long>>()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private suspend fun cachedSignedUrl(bucket: String, path: String?): String? {
        if (path.isNullOrBlank()) return null
        val key = "$bucket/$path"
        val now = System.currentTimeMillis()
        signedUrlCache[key]?.let { (url, expiresAt) ->
            if (now < expiresAt) return url
        }
        return when (val res = storage.createSignedUrl(bucket, path, 3600)) {
            is AppResult.Success -> {
                signedUrlCache[key] = res.data to (now + 50 * 60_000L)
                res.data
            }
            is AppResult.Error -> null
        }
    }

    // ─── Profiles ──────────────────────────────────────────────────────────

    suspend fun getMyProfile(userId: String): AppResult<Profile?> {
        if (userId.isBlank()) return AppResult.Error("Missing authenticated user ID.", 401)
        val path = "/rest/v1/profiles?id=eq.${enc(userId)}&select=id,username,full_name,avatar_url,about,created_at&limit=1"
        return when (val res = client.request("GET", path, requireAuth = true)) {
            is AppResult.Success -> {
                val arr = client.parseJsonArray(res.data)
                if (arr.length() == 0) return AppResult.Success(null)
                AppResult.Success(parseProfile(arr.getJSONObject(0)))
            }
            is AppResult.Error -> res
        }
    }

    suspend fun upsertMyProfile(
        userId: String,
        fullName: String,
        username: String,
        about: String,
        avatarUrl: String? = null
    ): AppResult<Profile> {
        val cleanId = userId.trim()
        val cleanName = fullName.trim()
        val normalizedUser = username.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "")
        if (cleanId.isBlank()) return AppResult.Error("Could not determine authenticated user ID. Please sign in again.", 401)
        if (cleanName.length < 2) return AppResult.Error("Please enter your full name (at least 2 characters).")
        if (normalizedUser.length < 3) return AppResult.Error("Username must be at least 3 characters (letters, numbers, _ or .).")

        val body = JSONObject().apply {
            put("id", cleanId)
            put("full_name", cleanName)
            put("username", normalizedUser)
            put("about", about.trim().ifBlank { "Hey Dude! I am using hey Dude." })
            if (!avatarUrl.isNullOrBlank()) {
                put("avatar_url", avatarUrl.trim())
            }
        }.toString()

        val headers = mapOf("Prefer" to "resolution=merge-duplicates,return=representation")
        return when (
            val res = client.request(
                method = "POST",
                path = "/rest/v1/profiles?on_conflict=id",
                bodyJson = body,
                extraHeaders = headers,
                requireAuth = true
            )
        ) {
            is AppResult.Success -> {
                val arr = client.parseJsonArray(res.data)
                if (arr.length() > 0) {
                    AppResult.Success(parseProfile(arr.getJSONObject(0)))
                } else {
                    AppResult.Error("Profile could not be read back after saving. Check Supabase RLS policies for public.profiles (SELECT/INSERT/UPDATE where auth.uid() = id).")
                }
            }
            is AppResult.Error -> res
        }
    }

    suspend fun registerDeviceIdentityKey(userId: String, deviceName: String, appVersion: String): AppResult<Unit> {
        val pubKey = KeystoreManager.getOrCreateIdentityPublicKeyBase64() ?: return AppResult.Success(Unit)
        val deviceBody = JSONObject().apply {
            put("user_id", userId)
            put("device_name", deviceName)
            put("platform", "android")
            put("app_version", appVersion)
        }.toString()
        val devRes = client.request(
            "POST",
            "/rest/v1/user_devices",
            deviceBody,
            extraHeaders = mapOf("Prefer" to "return=representation")
        )
        if (devRes is AppResult.Success) {
            val arr = client.parseJsonArray(devRes.data)
            if (arr.length() > 0) {
                val deviceId = arr.getJSONObject(0).optString("id")
                if (deviceId.isNotBlank()) {
                    val encBody = JSONObject().apply {
                        put("user_id", userId)
                        put("device_id", deviceId)
                        put("identity_public_key", pubKey)
                        put("signed_prekey_public", pubKey)
                        put("signed_prekey_signature", "android-keystore-ec-v1")
                        put("registration_id", (1000..999999).random())
                    }.toString()
                    client.request(
                        "POST",
                        "/rest/v1/encryption_devices?on_conflict=user_id,device_id",
                        encBody,
                        extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates")
                    )
                }
            }
        }
        return AppResult.Success(Unit)
    }

    suspend fun searchUsers(query: String, myUserId: String): AppResult<List<ContactMatch>> {
        val q = query.trim()
        if (q.isEmpty()) return AppResult.Success(emptyList())
        val filter = "or=(full_name.ilike.*${enc(q)}*,username.ilike.*${enc(q)}*)&id=neq.${enc(myUserId)}&select=id,full_name,username,about,avatar_path&limit=25"
        return when (val res = client.request("GET", "/rest/v1/public_profiles?$filter")) {
            is AppResult.Success -> {
                val arr = client.parseJsonArray(res.data)
                val list = mutableListOf<ContactMatch>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val path = o.optString("avatar_path", "").ifBlank { null }
                    list.add(
                        ContactMatch(
                            userId = o.getString("id"),
                            fullName = o.optString("full_name", "User"),
                            username = o.optString("username", ""),
                            about = o.optString("about", ""),
                            avatarSignedUrl = cachedSignedUrl("avatars", path)
                        )
                    )
                }
                AppResult.Success(list)
            }
            is AppResult.Error -> res
        }
    }

    suspend fun discoverContactsByHashes(hashes: List<String>): AppResult<List<ContactMatch>> {
        if (hashes.isEmpty()) return AppResult.Success(emptyList())
        val payload = JSONObject().put("p_hashes", JSONArray(hashes.take(500))).toString()
        return when (val res = client.request("POST", "/rest/v1/rpc/discover_contacts_by_hash", payload)) {
            is AppResult.Success -> {
                val arr = client.parseJsonArray(res.data)
                val list = mutableListOf<ContactMatch>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val path = o.optString("avatar_path", "").ifBlank { null }
                    list.add(
                        ContactMatch(
                            userId = o.getString("id"),
                            fullName = o.optString("full_name", "User"),
                            username = o.optString("username", ""),
                            about = o.optString("about", ""),
                            avatarSignedUrl = cachedSignedUrl("avatars", path)
                        )
                    )
                }
                AppResult.Success(list)
            }
            is AppResult.Error -> res
        }
    }

    suspend fun setPresence(userId: String, online: Boolean) {
        val body = JSONObject().apply {
            put("user_id", userId)
            put("is_online", online)
            put("last_seen_at", TimeUtils.isoNow())
        }.toString()
        client.request(
            "POST",
            "/rest/v1/user_presence?on_conflict=user_id",
            body,
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates")
        )
    }

    // ─── Conversations & Groups ────────────────────────────────────────────

    suspend fun fetchConversations(myUserId: String): AppResult<List<ConversationSummary>> {
        val memPath = "/rest/v1/conversation_members?user_id=eq.${enc(myUserId)}&select=conversation_id,role,unread_count,is_pinned,is_archived,muted_until,conversations(id,type,title,description,avatar_path,last_message_preview,last_message_at)&order=is_pinned.desc"
        val res = client.request("GET", memPath)
        if (res is AppResult.Error) return res
        val arr = client.parseJsonArray((res as AppResult.Success).data)

        val result = mutableListOf<ConversationSummary>()
        for (i in 0 until arr.length()) {
            val row = arr.getJSONObject(i)
            val conv = row.optJSONObject("conversations") ?: continue
            val convId = conv.getString("id")
            val type = conv.optString("type", "direct")
            var title = conv.optString("title", "").ifBlank { "Conversation" }
            var avatarPath = conv.optString("avatar_path", "").ifBlank { null }
            var peerId: String? = null
            var peerOnline = false
            var peerLastSeen: String? = null

            if (type == "direct") {
                val peerRes = client.request(
                    "GET",
                    "/rest/v1/conversation_members?conversation_id=eq.${enc(convId)}&user_id=neq.${enc(myUserId)}&select=user_id&limit=1"
                )
                if (peerRes is AppResult.Success) {
                    val pArr = client.parseJsonArray(peerRes.data)
                    if (pArr.length() > 0) {
                        peerId = pArr.getJSONObject(0).optString("user_id")
                        val profRes = client.request(
                            "GET",
                            "/rest/v1/public_profiles?id=eq.${enc(peerId)}&select=full_name,avatar_path&limit=1"
                        )
                        if (profRes is AppResult.Success) {
                            val prArr = client.parseJsonArray(profRes.data)
                            if (prArr.length() > 0) {
                                val pr = prArr.getJSONObject(0)
                                title = pr.optString("full_name", title)
                                avatarPath = pr.optString("avatar_path", "").ifBlank { null }
                            }
                        }
                        val presRes = client.request(
                            "GET",
                            "/rest/v1/user_presence?user_id=eq.${enc(peerId)}&select=is_online,last_seen_at&limit=1"
                        )
                        if (presRes is AppResult.Success) {
                            val psArr = client.parseJsonArray(presRes.data)
                            if (psArr.length() > 0) {
                                peerOnline = psArr.getJSONObject(0).optBoolean("is_online", false)
                                peerLastSeen = psArr.getJSONObject(0).optString("last_seen_at", "").ifBlank { null }
                            }
                        }
                    }
                }
            }

            result.add(
                ConversationSummary(
                    id = convId,
                    type = type,
                    title = title,
                    description = conv.optString("description", "").ifBlank { null },
                    avatarPath = avatarPath,
                    avatarSignedUrl = cachedSignedUrl("avatars", avatarPath),
                    peerUserId = peerId,
                    peerOnline = peerOnline,
                    peerLastSeen = peerLastSeen,
                    lastMessagePreview = conv.optString("last_message_preview", ""),
                    lastMessageAt = conv.optString("last_message_at", ""),
                    unreadCount = row.optInt("unread_count", 0),
                    isPinned = row.optBoolean("is_pinned", false),
                    isArchived = row.optBoolean("is_archived", false),
                    isMuted = !row.isNull("muted_until"),
                    role = row.optString("role", "member")
                )
            )
        }
        return AppResult.Success(result.sortedWith(compareByDescending<ConversationSummary> { it.isPinned }.thenByDescending { it.lastMessageAt }))
    }

    suspend fun getOrCreateDirectConversation(targetUserId: String): AppResult<String> {
        val payload = JSONObject().put("target_user_id", targetUserId).toString()
        return when (val res = client.request("POST", "/rest/v1/rpc/get_or_create_direct_conversation", payload)) {
            is AppResult.Success -> AppResult.Success(res.data.trim().trim('"'))
            is AppResult.Error -> res
        }
    }

    suspend fun createGroup(title: String, description: String?, memberIds: List<String>): AppResult<String> {
        val payload = JSONObject().apply {
            put("p_title", title.trim())
            if (!description.isNullOrBlank()) put("p_description", description.trim())
            put("p_member_ids", JSONArray(memberIds))
        }.toString()
        return when (val res = client.request("POST", "/rest/v1/rpc/create_group_conversation", payload)) {
            is AppResult.Success -> AppResult.Success(res.data.trim().trim('"'))
            is AppResult.Error -> res
        }
    }

    suspend fun updateMemberFlag(conversationId: String, userId: String, field: String, value: Any?) {
        val body = JSONObject().apply {
            if (value == null) put(field, JSONObject.NULL) else put(field, value)
        }.toString()
        client.request(
            "PATCH",
            "/rest/v1/conversation_members?conversation_id=eq.${enc(conversationId)}&user_id=eq.${enc(userId)}",
            body
        )
    }

    suspend fun markConversationRead(conversationId: String, userId: String) {
        updateMemberFlag(conversationId, userId, "unread_count", 0)
    }

    // ─── Messages ──────────────────────────────────────────────────────────

    suspend fun fetchMessages(conversationId: String, limit: Int = 50): AppResult<List<ChatMessage>> {
        val path = "/rest/v1/messages?conversation_id=eq.${enc(conversationId)}&select=id,conversation_id,sender_id,type,body,reply_to_id,metadata,edited_at,deleted_for_everyone,created_at,message_reactions(emoji,user_id),message_receipts(status,user_id)&order=created_at.desc&limit=$limit"
        val res = client.request("GET", path)
        if (res is AppResult.Error) return res
        val arr = client.parseJsonArray((res as AppResult.Success).data)
        val me = client.currentSession()?.userId
        val list = mutableListOf<ChatMessage>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val meta = o.optJSONObject("metadata") ?: JSONObject()
            val bucket = meta.optString("bucket", "")
            val mediaPath = meta.optString("storage_path", "").ifBlank { null }
            val signed = if (bucket.isNotBlank() && mediaPath != null) cachedSignedUrl(bucket, mediaPath) else null

            val reactions = mutableListOf<MessageReaction>()
            val rArr = o.optJSONArray("message_reactions") ?: JSONArray()
            for (j in 0 until rArr.length()) {
                val r = rArr.getJSONObject(j)
                reactions.add(MessageReaction(r.optString("emoji"), r.optString("user_id")))
            }

            var receipt = "sent"
            val rcArr = o.optJSONArray("message_receipts") ?: JSONArray()
            for (j in 0 until rcArr.length()) {
                val rc = rcArr.getJSONObject(j)
                if (rc.optString("user_id") != me) {
                    val st = rc.optString("status")
                    if (st == "read") receipt = "read" else if (st == "delivered" && receipt != "read") receipt = "delivered"
                }
            }

            val waveList = mutableListOf<Float>()
            meta.optJSONArray("waveform")?.let { wa ->
                for (w in 0 until wa.length()) waveList.add(wa.optDouble(w, 0.3).toFloat())
            }

            list.add(
                ChatMessage(
                    id = o.getString("id"),
                    conversationId = o.getString("conversation_id"),
                    senderId = o.getString("sender_id"),
                    type = o.optString("type", "text"),
                    body = o.optString("body", "").ifBlank { null },
                    replyToId = o.optString("reply_to_id", "").ifBlank { null },
                    mediaPath = mediaPath,
                    mediaSignedUrl = signed,
                    fileName = meta.optString("file_name", "").ifBlank { null },
                    mimeType = meta.optString("mime_type", "").ifBlank { null },
                    durationMs = if (meta.has("duration_ms")) meta.optInt("duration_ms") else null,
                    waveform = waveList,
                    latitude = if (meta.has("latitude")) meta.optDouble("latitude") else null,
                    longitude = if (meta.has("longitude")) meta.optDouble("longitude") else null,
                    editedAt = o.optString("edited_at", "").ifBlank { null },
                    deletedForEveryone = o.optBoolean("deleted_for_everyone", false),
                    createdAt = o.optString("created_at", ""),
                    receiptStatus = receipt,
                    reactions = reactions
                )
            )
        }
        return AppResult.Success(list.reversed())
    }

    suspend fun sendMessage(
        conversationId: String,
        senderId: String,
        type: String = "text",
        body: String? = null,
        replyToId: String? = null,
        metadata: JSONObject = JSONObject()
    ): AppResult<ChatMessage> {
        val payload = JSONObject().apply {
            put("conversation_id", conversationId)
            put("sender_id", senderId)
            put("type", type)
            if (body != null) put("body", body)
            if (replyToId != null) put("reply_to_id", replyToId)
            put("metadata", metadata)
        }.toString()
        val headers = mapOf("Prefer" to "return=representation")
        return when (val res = client.request("POST", "/rest/v1/messages", payload, extraHeaders = headers)) {
            is AppResult.Success -> {
                val arr = client.parseJsonArray(res.data)
                if (arr.length() == 0) return AppResult.Error("Message not saved")
                val o = arr.getJSONObject(0)
                AppResult.Success(
                    ChatMessage(
                        id = o.getString("id"),
                        conversationId = o.getString("conversation_id"),
                        senderId = o.getString("sender_id"),
                        type = o.optString("type", type),
                        body = o.optString("body", "").ifBlank { null },
                        replyToId = o.optString("reply_to_id", "").ifBlank { null },
                        createdAt = o.optString("created_at", ""),
                        receiptStatus = "sent"
                    )
                )
            }
            is AppResult.Error -> res
        }
    }

    suspend fun uploadAndSendMediaMessage(
        conversationId: String,
        senderId: String,
        bucket: String,
        type: String,
        bytes: ByteArray,
        fileName: String,
        mimeType: String,
        caption: String? = null,
        durationMs: Int? = null,
        waveform: List<Float> = emptyList()
    ): AppResult<ChatMessage> {
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val path = "$conversationId/${UUID.randomUUID()}_$safeName"
        return when (val up = storage.uploadBytes(bucket, path, bytes, mimeType, upsert = false)) {
            is AppResult.Success -> {
                val meta = JSONObject().apply {
                    put("bucket", bucket)
                    put("storage_path", path)
                    put("file_name", safeName)
                    put("mime_type", mimeType)
                    put("size_bytes", bytes.size)
                    if (durationMs != null) put("duration_ms", durationMs)
                    if (waveform.isNotEmpty()) put("waveform", JSONArray(waveform))
                }
                sendMessage(conversationId, senderId, type, caption, metadata = meta)
            }
            is AppResult.Error -> up
        }
    }

    suspend fun toggleReaction(messageId: String, userId: String, emoji: String): AppResult<Unit> {
        val body = JSONObject().apply {
            put("message_id", messageId)
            put("user_id", userId)
            put("emoji", emoji)
        }.toString()
        val res = client.request(
            "POST",
            "/rest/v1/message_reactions?on_conflict=message_id,user_id",
            body,
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates")
        )
        return when (res) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> res
        }
    }

    suspend fun editMessage(messageId: String, newBody: String): AppResult<Unit> {
        val body = JSONObject().apply {
            put("body", newBody)
            put("edited_at", TimeUtils.isoNow())
        }.toString()
        return when (val res = client.request("PATCH", "/rest/v1/messages?id=eq.${enc(messageId)}", body)) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> res
        }
    }

    suspend fun deleteMessageForEveryone(messageId: String): AppResult<Unit> {
        val body = JSONObject().apply {
            put("deleted_for_everyone", true)
            put("body", JSONObject.NULL)
        }.toString()
        return when (val res = client.request("PATCH", "/rest/v1/messages?id=eq.${enc(messageId)}", body)) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> res
        }
    }

    suspend fun starMessage(userId: String, messageId: String): AppResult<Unit> {
        val body = JSONObject().put("user_id", userId).put("message_id", messageId).toString()
        return when (val res = client.request(
            "POST",
            "/rest/v1/starred_messages?on_conflict=user_id,message_id",
            body,
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates")
        )) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> res
        }
    }

    // ─── Statuses / Stories ────────────────────────────────────────────────

    suspend fun fetchStatuses(myUserId: String): AppResult<List<StatusItem>> {
        val nowIso = TimeUtils.isoNow()
        val path = "/rest/v1/statuses?expires_at=gt.${enc(nowIso)}&select=id,user_id,type,caption,background_hex,media_path,privacy,expires_at,created_at,status_views(viewer_id)&order=created_at.desc"
        val res = client.request("GET", path)
        if (res is AppResult.Error) return res
        val arr = client.parseJsonArray((res as AppResult.Success).data)
        val items = mutableListOf<StatusItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val uid = o.getString("user_id")
            var name = if (uid == myUserId) "My Status" else "hey Dude User"
            var avatarUrl: String? = null
            val pr = client.request("GET", "/rest/v1/public_profiles?id=eq.${enc(uid)}&select=full_name,avatar_path&limit=1")
            if (pr is AppResult.Success) {
                val pArr = client.parseJsonArray(pr.data)
                if (pArr.length() > 0) {
                    name = if (uid == myUserId) "My Status" else pArr.getJSONObject(0).optString("full_name", name)
                    avatarUrl = cachedSignedUrl("avatars", pArr.getJSONObject(0).optString("avatar_path", "").ifBlank { null })
                }
            }
            val views = o.optJSONArray("status_views") ?: JSONArray()
            var viewedByMe = false
            for (v in 0 until views.length()) {
                if (views.getJSONObject(v).optString("viewer_id") == myUserId) viewedByMe = true
            }
            val mediaPath = o.optString("media_path", "").ifBlank { null }
            items.add(
                StatusItem(
                    id = o.getString("id"),
                    userId = uid,
                    userName = name,
                    userAvatarUrl = avatarUrl,
                    type = o.optString("type", "text"),
                    caption = o.optString("caption", ""),
                    backgroundHex = o.optString("background_hex", "#1769E8"),
                    mediaPath = mediaPath,
                    mediaSignedUrl = cachedSignedUrl("status-media", mediaPath),
                    privacy = o.optString("privacy", "contacts"),
                    expiresAt = o.optString("expires_at", ""),
                    createdAt = o.optString("created_at", ""),
                    isViewed = viewedByMe,
                    viewCount = views.length()
                )
            )
        }
        return AppResult.Success(items)
    }

    suspend fun postTextStatus(userId: String, text: String, backgroundHex: String, privacy: String): AppResult<Unit> {
        val body = JSONObject().apply {
            put("user_id", userId)
            put("type", "text")
            put("caption", text.trim())
            put("background_hex", backgroundHex)
            put("privacy", privacy)
        }.toString()
        return when (val res = client.request("POST", "/rest/v1/statuses", body)) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> res
        }
    }

    suspend fun postImageStatus(userId: String, bytes: ByteArray, mimeType: String, caption: String, privacy: String): AppResult<Unit> {
        val path = "$userId/${UUID.randomUUID()}.jpg"
        return when (val up = storage.uploadBytes("status-media", path, bytes, mimeType, upsert = false)) {
            is AppResult.Success -> {
                val body = JSONObject().apply {
                    put("user_id", userId)
                    put("type", "image")
                    put("caption", caption.trim())
                    put("media_path", path)
                    put("mime_type", mimeType)
                    put("privacy", privacy)
                }.toString()
                when (val res = client.request("POST", "/rest/v1/statuses", body)) {
                    is AppResult.Success -> AppResult.Success(Unit)
                    is AppResult.Error -> res
                }
            }
            is AppResult.Error -> up
        }
    }

    suspend fun markStatusViewed(statusId: String, viewerId: String) {
        val body = JSONObject().put("status_id", statusId).put("viewer_id", viewerId).toString()
        client.request(
            "POST",
            "/rest/v1/status_views?on_conflict=status_id,viewer_id",
            body,
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates")
        )
    }

    // ─── Calls & Signaling ─────────────────────────────────────────────────

    suspend fun fetchCallHistory(myUserId: String): AppResult<List<CallRecord>> {
        val path = "/rest/v1/calls?select=id,conversation_id,caller_id,call_type,status,duration_seconds,started_at,call_participants(user_id)&order=started_at.desc&limit=40"
        val res = client.request("GET", path)
        if (res is AppResult.Error) return res
        val arr = client.parseJsonArray((res as AppResult.Success).data)
        val records = mutableListOf<CallRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val callerId = o.optString("caller_id")
            val parts = o.optJSONArray("call_participants") ?: JSONArray()
            var peerId: String? = if (callerId != myUserId) callerId else null
            if (peerId == null) {
                for (j in 0 until parts.length()) {
                    val uid = parts.getJSONObject(j).optString("user_id")
                    if (uid != myUserId) peerId = uid
                }
            }
            var peerName = "hey Dude Call"
            var peerAvatar: String? = null
            if (peerId != null) {
                val pr = client.request("GET", "/rest/v1/public_profiles?id=eq.${enc(peerId)}&select=full_name,avatar_path&limit=1")
                if (pr is AppResult.Success) {
                    val pArr = client.parseJsonArray(pr.data)
                    if (pArr.length() > 0) {
                        peerName = pArr.getJSONObject(0).optString("full_name", peerName)
                        peerAvatar = cachedSignedUrl("avatars", pArr.getJSONObject(0).optString("avatar_path", "").ifBlank { null })
                    }
                }
            }
            val status = o.optString("status", "ended")
            val dir = when {
                status == "missed" || status == "rejected" -> "missed"
                callerId == myUserId -> "outgoing"
                else -> "incoming"
            }
            records.add(
                CallRecord(
                    id = o.getString("id"),
                    conversationId = o.optString("conversation_id", "").ifBlank { null },
                    peerUserId = peerId,
                    peerName = peerName,
                    peerAvatarUrl = peerAvatar,
                    callType = o.optString("call_type", "voice"),
                    direction = dir,
                    status = status,
                    durationSeconds = o.optInt("duration_seconds", 0),
                    startedAt = o.optString("started_at", "")
                )
            )
        }
        return AppResult.Success(records)
    }

    suspend fun startCallSession(
        callerId: String,
        peerUserId: String,
        conversationId: String?,
        callType: String
    ): AppResult<String> {
        val body = JSONObject().apply {
            put("caller_id", callerId)
            if (conversationId != null) put("conversation_id", conversationId)
            put("call_type", callType)
            put("status", "ringing")
        }.toString()
        val res = client.request("POST", "/rest/v1/calls", body, extraHeaders = mapOf("Prefer" to "return=representation"))
        if (res is AppResult.Error) return res
        val arr = client.parseJsonArray((res as AppResult.Success).data)
        if (arr.length() == 0) return AppResult.Error("Unable to initiate call.")
        val callId = arr.getJSONObject(0).getString("id")

        // Register caller and peer in call_participants
        listOf(callerId to "joined", peerUserId to "ringing").forEach { (uid, state) ->
            val pBody = JSONObject().put("call_id", callId).put("user_id", uid).put("state", state).toString()
            client.request("POST", "/rest/v1/call_participants", pBody)
        }
        return AppResult.Success(callId)
    }

    suspend fun endCallSession(callId: String, status: String, durationSeconds: Int) {
        val body = JSONObject().apply {
            put("status", status)
            put("duration_seconds", durationSeconds)
            put("ended_at", TimeUtils.isoNow())
        }.toString()
        client.request("PATCH", "/rest/v1/calls?id=eq.${enc(callId)}", body)
    }

    suspend fun sendCallSignal(callId: String, senderId: String, recipientId: String, signalType: String, payload: JSONObject) {
        val body = JSONObject().apply {
            put("call_id", callId)
            put("sender_id", senderId)
            put("recipient_id", recipientId)
            put("signal_type", signalType)
            put("payload", payload)
        }.toString()
        client.request("POST", "/rest/v1/call_signals", body)
    }

    // ─── Block & Report ────────────────────────────────────────────────────

    suspend fun blockUser(blockerId: String, blockedId: String): AppResult<Unit> {
        val body = JSONObject().put("blocker_id", blockerId).put("blocked_id", blockedId).toString()
        return when (val res = client.request(
            "POST",
            "/rest/v1/user_blocks?on_conflict=blocker_id,blocked_id",
            body,
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates")
        )) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> res
        }
    }

    suspend fun reportUser(reporterId: String, reportedUserId: String, category: String, details: String): AppResult<Unit> {
        val body = JSONObject().apply {
            put("reporter_id", reporterId)
            put("reported_user_id", reportedUserId)
            put("category", category)
            put("details", details.take(1000))
        }.toString()
        return when (val res = client.request("POST", "/rest/v1/user_reports", body)) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Error -> res
        }
    }

    // ─── Helpers ───────────────────────────────────────────────────────────

    private suspend fun parseProfile(o: JSONObject): Profile {
        val rawAvatar = o.optString("avatar_url", "").ifBlank { null }
        val resolvedAvatarUrl = when {
            rawAvatar == null -> null
            rawAvatar.startsWith("http://", ignoreCase = true) ||
                rawAvatar.startsWith("https://", ignoreCase = true) -> rawAvatar
            else -> cachedSignedUrl("avatars", rawAvatar)
        }
        val fullName = o.optString("full_name", "").trim()
        val username = o.optString("username", "").trim()
        return Profile(
            id = o.getString("id"),
            fullName = fullName,
            username = username,
            about = o.optString("about", "Hey Dude! I am using hey Dude.").ifBlank { "Hey Dude! I am using hey Dude." },
            avatarPath = rawAvatar,
            avatarSignedUrl = resolvedAvatarUrl,
            isVerified = false,
            profileCompleted = fullName.length >= 2 && username.length >= 3,
            createdAt = o.optString("created_at", "")
        )
    }
}
