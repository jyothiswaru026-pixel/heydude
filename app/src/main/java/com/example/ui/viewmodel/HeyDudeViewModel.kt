package com.example.ui.viewmodel

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.config.SupabaseConfig
import com.example.data.model.ActiveCallState
import com.example.data.model.AppResult
import com.example.data.model.CallRecord
import com.example.data.model.ChatMessage
import com.example.data.model.ContactMatch
import com.example.data.model.ConversationSummary
import com.example.data.model.CountryCode
import com.example.data.model.Profile
import com.example.data.model.SUPPORTED_COUNTRIES
import com.example.data.model.StatusItem
import com.example.data.model.UserSession
import com.example.data.preferences.ChatWallpaper
import com.example.data.preferences.FontSizeOption
import com.example.data.preferences.LocalPrefs
import com.example.data.preferences.ThemeMode
import com.example.ui.state.AppContainer
import com.example.util.ContactUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

sealed class AuthGateState {
    data object Checking : AuthGateState()
    data object Unauthenticated : AuthGateState()
    data class AwaitingOtp(val e164Phone: String) : AuthGateState()
    data class SessionRetry(val session: UserSession, val message: String) : AuthGateState()
    data class NeedsProfile(val session: UserSession, val existingProfile: Profile? = null) : AuthGateState()
    data class Authenticated(val session: UserSession, val profile: Profile) : AuthGateState()
}

data class MainUiState(
    val authGate: AuthGateState = AuthGateState.Checking,
    val selectedCountry: CountryCode = SUPPORTED_COUNTRIES.first(),
    val phoneInput: String = "",
    val otpInput: String = "",
    val otpCooldownSeconds: Int = 0,
    val isLoading: Boolean = false,
    val bannerError: String? = null,
    val bannerSuccess: String? = null,
    val conversations: List<ConversationSummary> = emptyList(),
    val activeConversation: ConversationSummary? = null,
    val messages: List<ChatMessage> = emptyList(),
    val isLoadingMessages: Boolean = false,
    val statuses: List<StatusItem> = emptyList(),
    val calls: List<CallRecord> = emptyList(),
    val searchResults: List<ContactMatch> = emptyList(),
    val discoveredContacts: List<ContactMatch> = emptyList(),
    val isSearchingUsers: Boolean = false,
    val replyToMessage: ChatMessage? = null,
    val editingMessage: ChatMessage? = null,
    val activeCall: ActiveCallState? = null,
    val viewerMediaUrl: String? = null,
    val viewerCaption: String? = null,
    val isSupabaseConfigured: Boolean = SupabaseConfig.isConfigured
)

class HeyDudeViewModel(private val container: AppContainer) : ViewModel() {

    private val _ui = MutableStateFlow(MainUiState())
    val ui: StateFlow<MainUiState> = _ui.asStateFlow()

    val prefs: StateFlow<LocalPrefs> = container.preferences.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LocalPrefs())

    private var cooldownJob: Job? = null
    private var callTimerJob: Job? = null
    private var realtimeJob: Job? = null

    init {
        container.supabaseClient.onSessionExpired = {
            viewModelScope.launch {
                container.realtimeClient.disconnect()
                _ui.update {
                    it.copy(
                        authGate = AuthGateState.Unauthenticated,
                        bannerError = "Your session expired. Please verify your phone number again."
                    )
                }
            }
        }
        bootstrapSession()
    }

    private fun bootstrapSession() {
        viewModelScope.launch {
            delay(850L) // Brief branded splash transition
            if (!SupabaseConfig.isConfigured) {
                _ui.update {
                    it.copy(
                        authGate = AuthGateState.Unauthenticated,
                        isSupabaseConfigured = false
                    )
                }
                return@launch
            }
            val cached = container.authRepository.getCachedSession()
            if (cached == null) {
                _ui.update { it.copy(authGate = AuthGateState.Unauthenticated) }
                return@launch
            }
            when (val res = container.authRepository.validateSession()) {
                is AppResult.Success -> loadProfileAndEnter(res.data)
                is AppResult.Error -> {
                    if (res.code == 401 || res.code == 403) {
                        _ui.update { it.copy(authGate = AuthGateState.Unauthenticated, bannerError = null) }
                    } else {
                        _ui.update {
                            it.copy(
                                authGate = AuthGateState.SessionRetry(cached, res.message),
                                isLoading = false,
                                bannerError = res.message
                            )
                        }
                    }
                }
            }
        }
    }

    fun retrySessionCheck() {
        val cached = container.authRepository.getCachedSession() ?: run {
            _ui.update { it.copy(authGate = AuthGateState.Unauthenticated) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true, bannerError = null) }
            when (val res = container.authRepository.validateSession()) {
                is AppResult.Success -> loadProfileAndEnter(res.data)
                is AppResult.Error -> {
                    if (res.code == 401 || res.code == 403) {
                        _ui.update { it.copy(authGate = AuthGateState.Unauthenticated, isLoading = false, bannerError = res.message) }
                    } else {
                        _ui.update {
                            it.copy(
                                authGate = AuthGateState.SessionRetry(cached, res.message),
                                isLoading = false,
                                bannerError = res.message
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun loadProfileAndEnter(session: UserSession) {
        when (val pRes = container.messagingRepository.getMyProfile(session.userId)) {
            is AppResult.Success -> {
                val profile = pRes.data
                if (profile != null && profile.profileCompleted) {
                    _ui.update {
                        it.copy(
                            authGate = AuthGateState.Authenticated(session, profile),
                            isLoading = false,
                            bannerError = null
                        )
                    }
                    startRealtimeAndRefresh(session.userId)
                } else {
                    _ui.update {
                        it.copy(
                            authGate = AuthGateState.NeedsProfile(session, existingProfile = profile),
                            isLoading = false,
                            bannerError = null
                        )
                    }
                }
            }
            is AppResult.Error -> {
                when (pRes.code) {
                    401 -> {
                        container.authRepository.signOut()
                        _ui.update {
                            it.copy(
                                authGate = AuthGateState.Unauthenticated,
                                isLoading = false,
                                bannerError = pRes.message
                            )
                        }
                    }
                    403 -> {
                        _ui.update {
                            it.copy(
                                authGate = AuthGateState.SessionRetry(session, pRes.message),
                                isLoading = false,
                                bannerError = pRes.message
                            )
                        }
                    }
                    404 -> {
                        _ui.update {
                            it.copy(
                                authGate = AuthGateState.NeedsProfile(session),
                                isLoading = false,
                                bannerError = pRes.message
                            )
                        }
                    }
                    else -> {
                        _ui.update {
                            it.copy(
                                authGate = AuthGateState.SessionRetry(session, pRes.message),
                                isLoading = false,
                                bannerError = pRes.message
                            )
                        }
                    }
                }
            }
        }
    }

    private fun startRealtimeAndRefresh(userId: String) {
        container.realtimeClient.connect(userId)
        realtimeJob?.cancel()
        realtimeJob = viewModelScope.launch {
            container.messagingRepository.setPresence(userId, true)
            launch { refreshAllData(userId) }
            container.realtimeClient.events.collect { ev ->
                when (ev.table) {
                    "messages" -> {
                        val activeId = _ui.value.activeConversation?.id
                        val evConv = ev.record.optString("conversation_id")
                        if (activeId != null && evConv == activeId) {
                            loadMessages(activeId)
                        }
                        loadConversations(userId)
                    }
                    "conversations", "conversation_members", "message_reactions", "message_receipts" -> {
                        loadConversations(userId)
                        _ui.value.activeConversation?.id?.let { loadMessages(it) }
                    }
                    "statuses" -> loadStatuses(userId)
                    "calls" -> {
                        loadCalls(userId)
                        if (ev.eventType == "INSERT") {
                            val callerId = ev.record.optString("caller_id")
                            val status = ev.record.optString("status")
                            if (callerId != userId && status == "ringing" && _ui.value.activeCall == null) {
                                _ui.update {
                                    it.copy(
                                        activeCall = ActiveCallState(
                                            callId = ev.record.optString("id"),
                                            peerUserId = callerId,
                                            peerName = "Incoming call",
                                            callType = ev.record.optString("call_type", "voice"),
                                            isIncoming = true,
                                            status = "ringing"
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ─── Auth Actions ──────────────────────────────────────────────────────

    fun selectCountry(country: CountryCode) {
        _ui.update { it.copy(selectedCountry = country, bannerError = null) }
    }

    fun updatePhoneInput(value: String) {
        val dialDigits = _ui.value.selectedCountry.dialCode.filter { it.isDigit() }
        val trimmed = value.trim()
        var digits = trimmed.filter { it.isDigit() }

        // If the user pastes a full E.164 number (+91...) matching the selected country, strip the dial code once
        if (trimmed.startsWith("+") && digits.startsWith(dialDigits) && digits.length > dialDigits.length) {
            digits = digits.removePrefix(dialDigits)
        } else if (dialDigits == "91" && digits.startsWith("91") && digits.length == 12) {
            digits = digits.removePrefix("91")
        }
        // Strip leading national trunk zero (e.g. 09876543210 -> 9876543210)
        if (digits.startsWith("0") && digits.length == _ui.value.selectedCountry.maxDigits + 1) {
            digits = digits.removePrefix("0")
        }

        _ui.update { it.copy(phoneInput = digits.take(15), bannerError = null) }
    }

    fun updateOtpInput(value: String) {
        val digits = value.filter { it.isDigit() }.take(6)
        _ui.update { it.copy(otpInput = digits, bannerError = null) }
    }

    fun sendOtp() {
        val state = _ui.value
        if (!SupabaseConfig.isConfigured) {
            _ui.update {
                it.copy(bannerError = "Supabase credentials missing. Add SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets.")
            }
            return
        }
        val country = state.selectedCountry
        val dialDigits = country.dialCode.filter { it.isDigit() }
        var localDigits = state.phoneInput.filter { it.isDigit() }
        if (localDigits.startsWith(dialDigits) && localDigits.length == dialDigits.length + country.maxDigits) {
            localDigits = localDigits.removePrefix(dialDigits)
        }
        if (localDigits.startsWith("0") && localDigits.length == country.maxDigits + 1) {
            localDigits = localDigits.removePrefix("0")
        }
        if (localDigits.length < country.minDigits || localDigits.length > country.maxDigits) {
            _ui.update {
                it.copy(bannerError = "Enter a valid ${country.name} mobile number (${country.minDigits} digits).")
            }
            return
        }
        val e164 = "+$dialDigits$localDigits"
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true, bannerError = null, bannerSuccess = null) }
            when (val res = container.authRepository.sendPhoneOtp(e164)) {
                is AppResult.Success -> {
                    _ui.update {
                        it.copy(
                            isLoading = false,
                            authGate = AuthGateState.AwaitingOtp(e164),
                            otpInput = "",
                            bannerSuccess = "Verification code sent to $e164"
                        )
                    }
                    startOtpCooldown(60)
                }
                is AppResult.Error -> _ui.update {
                    it.copy(isLoading = false, bannerError = res.message)
                }
            }
        }
    }

    fun resendOtp() {
        val gate = _ui.value.authGate as? AuthGateState.AwaitingOtp ?: return
        if (_ui.value.otpCooldownSeconds > 0) return
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true, bannerError = null) }
            when (val res = container.authRepository.sendPhoneOtp(gate.e164Phone)) {
                is AppResult.Success -> {
                    _ui.update {
                        it.copy(isLoading = false, bannerSuccess = "New OTP code sent to ${gate.e164Phone}")
                    }
                    startOtpCooldown(60)
                }
                is AppResult.Error -> _ui.update {
                    it.copy(isLoading = false, bannerError = res.message)
                }
            }
        }
    }

    fun verifyOtp() {
        val gate = _ui.value.authGate as? AuthGateState.AwaitingOtp ?: return
        val code = _ui.value.otpInput
        if (code.length != 6) {
            _ui.update { it.copy(bannerError = "Please enter the full 6-digit OTP code.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true, bannerError = null, bannerSuccess = null) }
            when (val res = container.authRepository.verifyPhoneOtp(gate.e164Phone, code)) {
                is AppResult.Success -> {
                    cooldownJob?.cancel()
                    loadProfileAndEnter(res.data)
                }
                is AppResult.Error -> _ui.update {
                    it.copy(isLoading = false, bannerError = res.message)
                }
            }
        }
    }

    fun changePhoneNumber() {
        cooldownJob?.cancel()
        _ui.update {
            it.copy(
                authGate = AuthGateState.Unauthenticated,
                otpInput = "",
                otpCooldownSeconds = 0,
                bannerError = null,
                bannerSuccess = null
            )
        }
    }

    private fun startOtpCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            for (s in seconds downTo 0) {
                _ui.update { it.copy(otpCooldownSeconds = s) }
                if (s > 0) delay(1000L)
            }
        }
    }

    fun completeProfile(
        fullName: String,
        username: String,
        about: String,
        avatarBytes: ByteArray? = null,
        avatarMime: String = "image/jpeg"
    ) {
        val gate = _ui.value.authGate
        val existingAvatarUrl = when (gate) {
            is AuthGateState.NeedsProfile -> gate.existingProfile?.avatarPath
            is AuthGateState.Authenticated -> gate.profile.avatarPath
            else -> return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true, bannerError = null, bannerSuccess = null) }

            // Always fetch the currently authenticated user's authoritative UUID from Supabase Auth (/auth/v1/user).
            val authedSession = when (val userRes = container.authRepository.getUser()) {
                is AppResult.Success -> userRes.data
                is AppResult.Error -> {
                    if (userRes.code == 401 || userRes.code == 403) {
                        _ui.update {
                            it.copy(
                                isLoading = false,
                                authGate = AuthGateState.Unauthenticated,
                                bannerError = "Your session expired. Please verify your phone number again."
                            )
                        }
                    } else {
                        _ui.update { it.copy(isLoading = false, bannerError = userRes.message) }
                    }
                    return@launch
                }
            }

            var avatarUrl: String? = existingAvatarUrl
            if (avatarBytes != null) {
                val uploadPath = "${authedSession.userId}/avatar.jpg"
                when (val up = container.storageRepository.uploadBytes("avatars", uploadPath, avatarBytes, avatarMime)) {
                    is AppResult.Success -> avatarUrl = up.data
                    is AppResult.Error -> {
                        _ui.update { it.copy(isLoading = false, bannerError = up.message) }
                        return@launch
                    }
                }
            }

            when (val res = container.messagingRepository.upsertMyProfile(
                userId = authedSession.userId,
                fullName = fullName,
                username = username,
                about = about,
                avatarUrl = avatarUrl
            )) {
                is AppResult.Success -> {
                    runCatching {
                        container.messagingRepository.registerDeviceIdentityKey(
                            authedSession.userId,
                            "${Build.MANUFACTURER} ${Build.MODEL}",
                            BuildConfig.VERSION_NAME
                        )
                    }
                    _ui.update {
                        it.copy(
                            isLoading = false,
                            authGate = AuthGateState.Authenticated(authedSession, res.data),
                            bannerError = null,
                            bannerSuccess = "Profile saved"
                        )
                    }
                    startRealtimeAndRefresh(authedSession.userId)
                }
                is AppResult.Error -> _ui.update {
                    it.copy(isLoading = false, bannerError = res.message)
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            val uid = currentUserId()
            if (uid != null) {
                container.messagingRepository.setPresence(uid, false)
            }
            container.realtimeClient.disconnect()
            container.authRepository.signOut()
            _ui.update {
                MainUiState(
                    authGate = AuthGateState.Unauthenticated,
                    isSupabaseConfigured = SupabaseConfig.isConfigured
                )
            }
        }
    }

    // ─── Data Loading ──────────────────────────────────────────────────────

    fun refreshAllData(userId: String? = currentUserId()) {
        val uid = userId ?: return
        viewModelScope.launch { loadConversations(uid) }
        viewModelScope.launch { loadStatuses(uid) }
        viewModelScope.launch { loadCalls(uid) }
    }

    private suspend fun loadConversations(userId: String) {
        when (val res = container.messagingRepository.fetchConversations(userId)) {
            is AppResult.Success -> _ui.update { it.copy(conversations = res.data) }
            is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
        }
    }

    private suspend fun loadStatuses(userId: String) {
        when (val res = container.messagingRepository.fetchStatuses(userId)) {
            is AppResult.Success -> _ui.update { it.copy(statuses = res.data) }
            is AppResult.Error -> Unit
        }
    }

    private suspend fun loadCalls(userId: String) {
        when (val res = container.messagingRepository.fetchCallHistory(userId)) {
            is AppResult.Success -> _ui.update { it.copy(calls = res.data) }
            is AppResult.Error -> Unit
        }
    }

    // ─── Conversations & Messaging ─────────────────────────────────────────

    fun openConversation(conv: ConversationSummary) {
        _ui.update { it.copy(activeConversation = conv, messages = emptyList(), isLoadingMessages = true, replyToMessage = null, editingMessage = null) }
        viewModelScope.launch {
            loadMessages(conv.id)
            currentUserId()?.let { uid ->
                container.messagingRepository.markConversationRead(conv.id, uid)
                loadConversations(uid)
            }
        }
    }

    fun closeConversation() {
        _ui.update { it.copy(activeConversation = null, messages = emptyList(), replyToMessage = null, editingMessage = null) }
    }

    private suspend fun loadMessages(conversationId: String) {
        when (val res = container.messagingRepository.fetchMessages(conversationId)) {
            is AppResult.Success -> _ui.update { it.copy(messages = res.data, isLoadingMessages = false) }
            is AppResult.Error -> _ui.update { it.copy(isLoadingMessages = false, bannerError = res.message) }
        }
    }

    fun startDirectChatWith(targetUserId: String, onOpened: () -> Unit = {}) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true, bannerError = null) }
            when (val res = container.messagingRepository.getOrCreateDirectConversation(targetUserId)) {
                is AppResult.Success -> {
                    loadConversations(uid)
                    val conv = _ui.value.conversations.firstOrNull { it.id == res.data }
                    _ui.update { it.copy(isLoading = false) }
                    if (conv != null) {
                        openConversation(conv)
                        onOpened()
                    }
                }
                is AppResult.Error -> _ui.update { it.copy(isLoading = false, bannerError = res.message) }
            }
        }
    }

    fun createGroup(title: String, description: String, memberIds: List<String>, onCreated: () -> Unit) {
        val uid = currentUserId() ?: return
        if (title.trim().isEmpty()) {
            _ui.update { it.copy(bannerError = "Please enter a group name.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true, bannerError = null) }
            when (val res = container.messagingRepository.createGroup(title, description.ifBlank { null }, memberIds)) {
                is AppResult.Success -> {
                    loadConversations(uid)
                    _ui.update { it.copy(isLoading = false, bannerSuccess = "Group created") }
                    _ui.value.conversations.firstOrNull { it.id == res.data }?.let { openConversation(it) }
                    onCreated()
                }
                is AppResult.Error -> _ui.update { it.copy(isLoading = false, bannerError = res.message) }
            }
        }
    }

    fun sendTextMessage(text: String) {
        val conv = _ui.value.activeConversation ?: return
        val uid = currentUserId() ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val editing = _ui.value.editingMessage
        val reply = _ui.value.replyToMessage

        viewModelScope.launch {
            if (editing != null) {
                _ui.update { it.copy(editingMessage = null) }
                when (val res = container.messagingRepository.editMessage(editing.id, trimmed)) {
                    is AppResult.Success -> loadMessages(conv.id)
                    is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
                }
            } else {
                _ui.update { it.copy(replyToMessage = null) }
                when (val res = container.messagingRepository.sendMessage(conv.id, uid, "text", trimmed, replyToId = reply?.id)) {
                    is AppResult.Success -> {
                        loadMessages(conv.id)
                        loadConversations(uid)
                    }
                    is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
                }
            }
        }
    }

    fun sendMediaMessage(bucket: String, type: String, bytes: ByteArray, fileName: String, mimeType: String, caption: String? = null, durationMs: Int? = null, waveform: List<Float> = emptyList()) {
        val conv = _ui.value.activeConversation ?: return
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true) }
            when (val res = container.messagingRepository.uploadAndSendMediaMessage(
                conv.id, uid, bucket, type, bytes, fileName, mimeType, caption, durationMs, waveform
            )) {
                is AppResult.Success -> {
                    _ui.update { it.copy(isLoading = false) }
                    loadMessages(conv.id)
                    loadConversations(uid)
                }
                is AppResult.Error -> _ui.update { it.copy(isLoading = false, bannerError = res.message) }
            }
        }
    }

    fun sendLocationMessage(lat: Double, lng: Double) {
        val conv = _ui.value.activeConversation ?: return
        val uid = currentUserId() ?: return
        val meta = JSONObject().put("latitude", lat).put("longitude", lng)
        viewModelScope.launch {
            when (val res = container.messagingRepository.sendMessage(conv.id, uid, "location", "Shared location", metadata = meta)) {
                is AppResult.Success -> loadMessages(conv.id)
                is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
            }
        }
    }

    fun reactToMessage(messageId: String, emoji: String) {
        val conv = _ui.value.activeConversation ?: return
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            container.messagingRepository.toggleReaction(messageId, uid, emoji)
            loadMessages(conv.id)
        }
    }

    fun deleteMessageForEveryone(messageId: String) {
        val conv = _ui.value.activeConversation ?: return
        viewModelScope.launch {
            when (val res = container.messagingRepository.deleteMessageForEveryone(messageId)) {
                is AppResult.Success -> loadMessages(conv.id)
                is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
            }
        }
    }

    fun starMessage(messageId: String) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            when (val res = container.messagingRepository.starMessage(uid, messageId)) {
                is AppResult.Success -> _ui.update { it.copy(bannerSuccess = "Message starred") }
                is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
            }
        }
    }

    fun setReplyTarget(msg: ChatMessage?) = _ui.update { it.copy(replyToMessage = msg, editingMessage = null) }
    fun setEditTarget(msg: ChatMessage?) = _ui.update { it.copy(editingMessage = msg, replyToMessage = null) }

    fun togglePinConversation(conv: ConversationSummary) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            container.messagingRepository.updateMemberFlag(conv.id, uid, "is_pinned", !conv.isPinned)
            loadConversations(uid)
        }
    }

    fun toggleArchiveConversation(conv: ConversationSummary) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            container.messagingRepository.updateMemberFlag(conv.id, uid, "is_archived", !conv.isArchived)
            loadConversations(uid)
        }
    }

    fun blockUser(targetId: String) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            when (val res = container.messagingRepository.blockUser(uid, targetId)) {
                is AppResult.Success -> _ui.update { it.copy(bannerSuccess = "User blocked") }
                is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
            }
        }
    }

    fun reportUser(targetId: String, category: String, details: String) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            when (val res = container.messagingRepository.reportUser(uid, targetId, category, details)) {
                is AppResult.Success -> _ui.update { it.copy(bannerSuccess = "Report submitted") }
                is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
            }
        }
    }

    // ─── Contacts & Search ─────────────────────────────────────────────────

    fun searchUsers(query: String) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            _ui.update { it.copy(isSearchingUsers = true) }
            if (query.isNotBlank()) container.preferences.addRecentSearch(query)
            when (val res = container.messagingRepository.searchUsers(query, uid)) {
                is AppResult.Success -> _ui.update { it.copy(searchResults = res.data, isSearchingUsers = false) }
                is AppResult.Error -> _ui.update { it.copy(isSearchingUsers = false, bannerError = res.message) }
            }
        }
    }

    fun syncHashedContacts(context: Context) {
        viewModelScope.launch {
            _ui.update { it.copy(isSearchingUsers = true) }
            val hashes = ContactUtils.readHashedPhoneNumbers(context, _ui.value.selectedCountry.dialCode)
            when (val res = container.messagingRepository.discoverContactsByHashes(hashes)) {
                is AppResult.Success -> _ui.update {
                    it.copy(
                        discoveredContacts = res.data,
                        isSearchingUsers = false,
                        bannerSuccess = "Found ${res.data.size} hey Dude contacts"
                    )
                }
                is AppResult.Error -> _ui.update { it.copy(isSearchingUsers = false, bannerError = res.message) }
            }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { container.preferences.clearRecentSearches() }
    }

    // ─── Statuses ──────────────────────────────────────────────────────────

    fun postTextStatus(text: String, bgHex: String, privacy: String) {
        val uid = currentUserId() ?: return
        if (text.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true) }
            when (val res = container.messagingRepository.postTextStatus(uid, text, bgHex, privacy)) {
                is AppResult.Success -> {
                    _ui.update { it.copy(isLoading = false, bannerSuccess = "Status posted (expires in 24h)") }
                    loadStatuses(uid)
                }
                is AppResult.Error -> _ui.update { it.copy(isLoading = false, bannerError = res.message) }
            }
        }
    }

    fun postImageStatus(bytes: ByteArray, mimeType: String, caption: String, privacy: String) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true) }
            when (val res = container.messagingRepository.postImageStatus(uid, bytes, mimeType, caption, privacy)) {
                is AppResult.Success -> {
                    _ui.update { it.copy(isLoading = false, bannerSuccess = "Photo status posted") }
                    loadStatuses(uid)
                }
                is AppResult.Error -> _ui.update { it.copy(isLoading = false, bannerError = res.message) }
            }
        }
    }

    fun markStatusViewed(statusId: String) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            container.messagingRepository.markStatusViewed(statusId, uid)
            loadStatuses(uid)
        }
    }

    // ─── Calls & Signaling ─────────────────────────────────────────────────

    fun startCall(peerUserId: String, peerName: String, peerAvatar: String?, conversationId: String?, callType: String) {
        val uid = currentUserId() ?: return
        viewModelScope.launch {
            when (val res = container.messagingRepository.startCallSession(uid, peerUserId, conversationId, callType)) {
                is AppResult.Success -> {
                    val callId = res.data
                    _ui.update {
                        it.copy(
                            activeCall = ActiveCallState(
                                callId = callId,
                                peerUserId = peerUserId,
                                peerName = peerName,
                                peerAvatarUrl = peerAvatar,
                                callType = callType,
                                isIncoming = false,
                                status = "ringing",
                                isVideoEnabled = callType == "video"
                            )
                        )
                    }
                    // Send initial SDP signaling envelope placeholder for WebRTC peer handoff
                    container.messagingRepository.sendCallSignal(
                        callId, uid, peerUserId, "offer",
                        JSONObject().put("call_type", callType).put("turn_configured", SupabaseConfig.isTurnConfigured)
                    )
                    startCallTimer()
                }
                is AppResult.Error -> _ui.update { it.copy(bannerError = res.message) }
            }
        }
    }

    fun acceptIncomingCall() {
        val call = _ui.value.activeCall ?: return
        _ui.update { it.copy(activeCall = call.copy(status = "active")) }
        startCallTimer()
    }

    fun endActiveCall() {
        val call = _ui.value.activeCall ?: return
        callTimerJob?.cancel()
        viewModelScope.launch {
            val status = if (call.elapsedSeconds > 0) "ended" else if (call.isIncoming) "rejected" else "missed"
            container.messagingRepository.endCallSession(call.callId, status, call.elapsedSeconds)
            currentUserId()?.let { uid ->
                container.messagingRepository.sendCallSignal(call.callId, uid, call.peerUserId, "hangup", JSONObject())
                loadCalls(uid)
            }
        }
        _ui.update { it.copy(activeCall = null) }
    }

    fun toggleCallMute() = _ui.update { s -> s.copy(activeCall = s.activeCall?.copy(isMuted = !s.activeCall.isMuted)) }
    fun toggleCallSpeaker() = _ui.update { s -> s.copy(activeCall = s.activeCall?.copy(isSpeakerOn = !s.activeCall.isSpeakerOn)) }
    fun toggleCallVideo() = _ui.update { s -> s.copy(activeCall = s.activeCall?.copy(isVideoEnabled = !s.activeCall.isVideoEnabled)) }
    fun switchCallCamera() = _ui.update { s -> s.copy(activeCall = s.activeCall?.copy(isFrontCamera = !s.activeCall.isFrontCamera)) }

    private fun startCallTimer() {
        callTimerJob?.cancel()
        callTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _ui.update { s ->
                    val c = s.activeCall ?: return@update s
                    s.copy(activeCall = c.copy(elapsedSeconds = c.elapsedSeconds + 1))
                }
            }
        }
    }

    // ─── Media Viewer ──────────────────────────────────────────────────────

    fun openMediaViewer(url: String, caption: String?) {
        _ui.update { it.copy(viewerMediaUrl = url, viewerCaption = caption) }
    }

    fun closeMediaViewer() {
        _ui.update { it.copy(viewerMediaUrl = null, viewerCaption = null) }
    }

    // ─── Preferences ───────────────────────────────────────────────────────

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { container.preferences.setTheme(mode) }
    fun setFontSize(size: FontSizeOption) = viewModelScope.launch { container.preferences.setFontSize(size) }
    fun setWallpaper(wp: ChatWallpaper) = viewModelScope.launch { container.preferences.setWallpaper(wp) }
    fun setEnterToSend(v: Boolean) = viewModelScope.launch { container.preferences.setEnterToSend(v) }
    fun setNotificationsEnabled(v: Boolean) = viewModelScope.launch { container.preferences.setNotificationsEnabled(v) }
    fun setNotificationSound(v: Boolean) = viewModelScope.launch { container.preferences.setNotificationSound(v) }
    fun setNotificationVibrate(v: Boolean) = viewModelScope.launch { container.preferences.setNotificationVibrate(v) }
    fun setNotificationPreview(v: Boolean) = viewModelScope.launch { container.preferences.setNotificationPreview(v) }
    fun setReadReceipts(v: Boolean) = viewModelScope.launch { container.preferences.setReadReceipts(v) }
    fun setLastSeenVisibility(v: String) = viewModelScope.launch { container.preferences.setLastSeenVisibility(v) }
    fun setPhotoVisibility(v: String) = viewModelScope.launch { container.preferences.setPhotoVisibility(v) }
    fun setAboutVisibility(v: String) = viewModelScope.launch { container.preferences.setAboutVisibility(v) }
    fun setMediaAutoDownload(v: String) = viewModelScope.launch { container.preferences.setMediaAutoDownload(v) }

    fun dismissBanners() = _ui.update { it.copy(bannerError = null, bannerSuccess = null) }

    fun currentUserId(): String? = when (val g = _ui.value.authGate) {
        is AuthGateState.Authenticated -> g.session.userId
        is AuthGateState.NeedsProfile -> g.session.userId
        is AuthGateState.SessionRetry -> g.session.userId
        else -> null
    }

    fun currentProfile(): Profile? = (_ui.value.authGate as? AuthGateState.Authenticated)?.profile

    override fun onCleared() {
        super.onCleared()
        cooldownJob?.cancel()
        callTimerJob?.cancel()
        realtimeJob?.cancel()
        container.realtimeClient.disconnect()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HeyDudeViewModel(container) as T
        }
    }
}
