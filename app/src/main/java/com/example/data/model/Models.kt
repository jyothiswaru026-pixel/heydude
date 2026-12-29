package com.example.data.model

sealed class AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>()
    data class Error(val message: String, val code: Int? = null) : AppResult<Nothing>()
}

data class CountryCode(
    val name: String,
    val dialCode: String,
    val flag: String,
    val iso: String,
    val minDigits: Int = 7,
    val maxDigits: Int = 12
)

val SUPPORTED_COUNTRIES = listOf(
    CountryCode("India", "+91", "\uD83C\uDDEE\uD83C\uDDF3", "IN", 10, 10),
    CountryCode("United States", "+1", "\uD83C\uDDFA\uD83C\uDDF8", "US", 10, 10),
    CountryCode("United Kingdom", "+44", "\uD83C\uDDEC\uD83C\uDDE7", "GB", 10, 10),
    CountryCode("United Arab Emirates", "+971", "\uD83C\uDDE6\uD83C\uDDEA", "AE", 9, 9),
    CountryCode("Singapore", "+65", "\uD83C\uDDF8\uD83C\uDDEC", "SG", 8, 8),
    CountryCode("Australia", "+61", "\uD83C\uDDE6\uD83C\uDDFA", "AU", 9, 9),
    CountryCode("Canada", "+1", "\uD83C\uDDE8\uD83C\uDDE6", "CA", 10, 10),
    CountryCode("Germany", "+49", "\uD83C\uDDE9\uD83C\uDDEA", "DE", 10, 11),
    CountryCode("France", "+33", "\uD83C\uDDEB\uD83C\uDDF7", "FR", 9, 9),
    CountryCode("Brazil", "+55", "\uD83C\uDDE7\uD83C\uDDF7", "BR", 10, 11)
)

data class UserSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String,
    val phone: String
) {
    fun isExpired(skewSeconds: Long = 45): Boolean {
        val now = System.currentTimeMillis() / 1000L
        return now + skewSeconds >= expiresAtEpochSec
    }
}

data class Profile(
    val id: String,
    val fullName: String,
    val username: String,
    val about: String = "Hey Dude! I am using hey Dude.",
    val avatarPath: String? = null,
    val avatarSignedUrl: String? = null,
    val isVerified: Boolean = false,
    val profileCompleted: Boolean = false,
    val createdAt: String = ""
)

data class ConversationSummary(
    val id: String,
    val type: String, // direct | group | community
    val title: String,
    val description: String? = null,
    val avatarPath: String? = null,
    val avatarSignedUrl: String? = null,
    val peerUserId: String? = null,
    val peerOnline: Boolean = false,
    val peerLastSeen: String? = null,
    val lastMessagePreview: String = "",
    val lastMessageAt: String = "",
    val unreadCount: Int = 0,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val role: String = "member",
    val memberCount: Int = 2
)

data class MessageReaction(
    val emoji: String,
    val userId: String
)

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String? = null,
    val type: String = "text", // text | image | video | voice | audio | document | location | contact | system
    val body: String? = null,
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val mediaPath: String? = null,
    val mediaSignedUrl: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val durationMs: Int? = null,
    val waveform: List<Float> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val editedAt: String? = null,
    val deletedForEveryone: Boolean = false,
    val createdAt: String = "",
    val receiptStatus: String = "sent", // sent | delivered | read
    val isStarred: Boolean = false,
    val isPinned: Boolean = false,
    val reactions: List<MessageReaction> = emptyList()
)

data class StatusItem(
    val id: String,
    val userId: String,
    val userName: String,
    val userAvatarUrl: String? = null,
    val type: String = "text", // text | image | video
    val caption: String = "",
    val backgroundHex: String = "#1769E8",
    val mediaPath: String? = null,
    val mediaSignedUrl: String? = null,
    val privacy: String = "contacts",
    val expiresAt: String = "",
    val createdAt: String = "",
    val isViewed: Boolean = false,
    val viewCount: Int = 0
)

data class CallRecord(
    val id: String,
    val conversationId: String? = null,
    val peerUserId: String?,
    val peerName: String,
    val peerAvatarUrl: String? = null,
    val callType: String, // voice | video
    val direction: String, // incoming | outgoing | missed
    val status: String,
    val durationSeconds: Int,
    val startedAt: String
)

data class ContactMatch(
    val userId: String,
    val fullName: String,
    val username: String,
    val about: String,
    val avatarSignedUrl: String? = null,
    val isBlocked: Boolean = false
)

data class ActiveCallState(
    val callId: String,
    val peerUserId: String,
    val peerName: String,
    val peerAvatarUrl: String? = null,
    val callType: String, // voice | video
    val isIncoming: Boolean,
    val status: String, // ringing | connecting | active | ended
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isVideoEnabled: Boolean = false,
    val isFrontCamera: Boolean = true,
    val elapsedSeconds: Int = 0
)
