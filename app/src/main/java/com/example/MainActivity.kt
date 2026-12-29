package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.StatusItem
import com.example.ui.screens.ActiveCallOverlay
import com.example.ui.screens.ChatsHomeScreen
import com.example.ui.screens.CommunitiesScreen
import com.example.ui.screens.ContactsSearchScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.MediaViewerOverlay
import com.example.ui.screens.NewGroupScreen
import com.example.ui.screens.OtpVerificationScreen
import com.example.ui.screens.PhoneLoginScreen
import com.example.ui.screens.ProfileSetupScreen
import com.example.ui.screens.SessionRetryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StatusUpdatesScreen
import com.example.ui.screens.StatusViewerOverlay
import com.example.ui.screens.CallsScreen
import com.example.ui.state.AppContainer
import com.example.ui.theme.BrandError
import com.example.ui.theme.BrandSuccess
import com.example.ui.theme.HeyDudeTheme
import com.example.ui.viewmodel.AuthGateState
import com.example.ui.viewmodel.HeyDudeViewModel

private data class NavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val MAIN_TABS = listOf(
    NavTab("Chats", Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat, "nav_chats"),
    NavTab("Updates", Icons.Filled.DonutLarge, Icons.Outlined.DonutLarge, "nav_updates"),
    NavTab("Communities", Icons.Filled.Groups, Icons.Outlined.Groups, "nav_communities"),
    NavTab("Calls", Icons.Filled.Call, Icons.Outlined.Call, "nav_calls"),
    NavTab("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

class MainActivity : ComponentActivity() {
    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        appContainer = AppContainer(applicationContext)

        setContent {
            val vm: HeyDudeViewModel = viewModel(factory = HeyDudeViewModel.Factory(appContainer))
            val prefs by vm.prefs.collectAsStateWithLifecycle()

            HeyDudeTheme(
                themeMode = prefs.themeMode,
                fontSize = prefs.fontSize,
                wallpaper = prefs.wallpaper
            ) {
                HeyDudeRoot(vm = vm)
            }
        }
    }
}

@Composable
private fun HeyDudeRoot(vm: HeyDudeViewModel) {
    val context = LocalContext.current
    val state by vm.ui.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()

    var currentTab by remember { mutableIntStateOf(0) }
    var showNewGroup by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var viewingStatus by remember { mutableStateOf<StatusItem?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.bannerError, state.bannerSuccess) {
        val msg = state.bannerError ?: state.bannerSuccess
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            vm.dismissBanners()
        }
    }

    when (val gate = state.authGate) {
        is AuthGateState.Checking -> SplashScreen()

        is AuthGateState.Unauthenticated -> {
            PhoneLoginScreen(
                selectedCountry = state.selectedCountry,
                phoneInput = state.phoneInput,
                isLoading = state.isLoading,
                isSupabaseConfigured = state.isSupabaseConfigured,
                errorMessage = state.bannerError,
                onSelectCountry = vm::selectCountry,
                onPhoneChange = vm::updatePhoneInput,
                onSendOtp = vm::sendOtp
            )
        }

        is AuthGateState.AwaitingOtp -> {
            OtpVerificationScreen(
                e164Phone = gate.e164Phone,
                otpInput = state.otpInput,
                cooldownSeconds = state.otpCooldownSeconds,
                isLoading = state.isLoading,
                errorMessage = state.bannerError,
                successMessage = state.bannerSuccess,
                onOtpChange = vm::updateOtpInput,
                onVerify = vm::verifyOtp,
                onResend = vm::resendOtp,
                onChangeNumber = vm::changePhoneNumber
            )
        }

        is AuthGateState.SessionRetry -> {
            SessionRetryScreen(
                message = gate.message,
                isLoading = state.isLoading,
                onRetry = vm::retrySessionCheck,
                onSignOut = vm::signOut
            )
        }

        is AuthGateState.NeedsProfile -> {
            ProfileSetupScreen(
                phoneLabel = gate.session.phone.ifBlank { "Supabase Account" },
                isLoading = state.isLoading,
                errorMessage = state.bannerError,
                initialName = gate.existingProfile?.fullName.orEmpty(),
                initialUsername = gate.existingProfile?.username.orEmpty(),
                initialAbout = gate.existingProfile?.about?.ifBlank { "Hey Dude! I am using hey Dude." }
                    ?: "Hey Dude! I am using hey Dude.",
                onSave = vm::completeProfile
            )
        }

        is AuthGateState.Authenticated -> {
            val activeConv = state.activeConversation
            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    snackbarHost = {
                        SnackbarHost(snackbarHostState) { data ->
                            Snackbar(
                                snackbarData = data,
                                containerColor = if (state.bannerError != null) BrandError else BrandSuccess
                            )
                        }
                    },
                    bottomBar = {
                        if (activeConv == null && !showNewGroup && !showSearch) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 4.dp
                            ) {
                                MAIN_TABS.forEachIndexed { idx, tab ->
                                    val selected = currentTab == idx
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = idx },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label, maxLines = 1) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag(tab.tag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = innerPadding.calculateBottomPadding())
                    ) {
                        when (currentTab) {
                            0 -> ChatsHomeScreen(
                                myProfile = gate.profile,
                                conversations = state.conversations,
                                statuses = state.statuses,
                                onOpenConversation = vm::openConversation,
                                onTogglePin = vm::togglePinConversation,
                                onToggleArchive = vm::toggleArchiveConversation,
                                onNewChat = { showSearch = true },
                                onNewGroup = { showNewGroup = true },
                                onSearch = { showSearch = true },
                                onOpenStatusComposer = { currentTab = 1 },
                                onViewStatus = { st ->
                                    viewingStatus = st
                                    vm.markStatusViewed(st.id)
                                },
                                onSwitchToUpdates = { currentTab = 1 },
                                onSwitchToCalls = { currentTab = 3 },
                                onOpenSettings = { currentTab = 4 },
                                onRefresh = { vm.refreshAllData(gate.session.userId) }
                            )

                            1 -> StatusUpdatesScreen(
                                myProfile = gate.profile,
                                statuses = state.statuses,
                                onPostTextStatus = vm::postTextStatus,
                                onPostImageStatus = vm::postImageStatus,
                                onViewStatus = { st ->
                                    viewingStatus = st
                                    vm.markStatusViewed(st.id)
                                },
                                onSearch = { showSearch = true }
                            )

                            2 -> CommunitiesScreen(
                                groups = state.conversations.filter { it.type != "direct" },
                                onOpenGroup = vm::openConversation,
                                onCreateGroup = { showNewGroup = true }
                            )

                            3 -> CallsScreen(
                                calls = state.calls,
                                onStartCall = vm::startCall,
                                onNewCallSearch = { showSearch = true }
                            )

                            4 -> SettingsScreen(
                                profile = gate.profile,
                                phoneLabel = gate.session.phone,
                                prefs = prefs,
                                onSelectTheme = vm::setTheme,
                                onSelectFontSize = vm::setFontSize,
                                onSelectWallpaper = vm::setWallpaper,
                                onToggleReadReceipts = vm::setReadReceipts,
                                onSetLastSeenVis = vm::setLastSeenVisibility,
                                onToggleNotifications = vm::setNotificationsEnabled,
                                onToggleSound = vm::setNotificationSound,
                                onToggleVibrate = vm::setNotificationVibrate,
                                onTogglePreview = vm::setNotificationPreview,
                                onToggleEnterToSend = vm::setEnterToSend,
                                onSignOut = vm::signOut
                            )
                        }
                    }
                }

                // Full-screen overlay destinations
                AnimatedVisibility(visible = activeConv != null, enter = fadeIn(), exit = fadeOut()) {
                    activeConv?.let { conv ->
                        ConversationScreen(
                            conversation = conv,
                            myUserId = gate.session.userId,
                            messages = state.messages,
                            isLoadingMessages = state.isLoadingMessages,
                            replyTarget = state.replyToMessage,
                            editTarget = state.editingMessage,
                            onBack = vm::closeConversation,
                            onSendText = vm::sendTextMessage,
                            onSendMedia = { bucket, type, bytes, fileName, mime, dur, wave ->
                                vm.sendMediaMessage(bucket, type, bytes, fileName, mime, null, dur, wave)
                            },
                            onSendLocation = vm::sendLocationMessage,
                            onReact = vm::reactToMessage,
                            onSetReply = vm::setReplyTarget,
                            onSetEdit = vm::setEditTarget,
                            onDeleteForEveryone = vm::deleteMessageForEveryone,
                            onStar = vm::starMessage,
                            onOpenMedia = vm::openMediaViewer,
                            onStartCall = { type ->
                                conv.peerUserId?.let { pid ->
                                    vm.startCall(pid, conv.title, conv.avatarSignedUrl, conv.id, type)
                                }
                            },
                            onBlockPeer = vm::blockUser,
                            onReportPeer = { pid -> vm.reportUser(pid, "spam", "Reported from chat") }
                        )
                    }
                }

                AnimatedVisibility(visible = showNewGroup, enter = fadeIn(), exit = fadeOut()) {
                    NewGroupScreen(
                        availableContacts = (state.searchResults + state.discoveredContacts).distinctBy { it.userId },
                        isLoading = state.isLoading,
                        onSearch = vm::searchUsers,
                        onCreateGroup = { title, desc, members ->
                            vm.createGroup(title, desc, members) { showNewGroup = false }
                        },
                        onBack = { showNewGroup = false }
                    )
                }

                AnimatedVisibility(visible = showSearch, enter = fadeIn(), exit = fadeOut()) {
                    ContactsSearchScreen(
                        searchResults = state.searchResults,
                        discoveredContacts = state.discoveredContacts,
                        recentSearches = prefs.recentSearches,
                        isSearching = state.isSearchingUsers,
                        onSearch = vm::searchUsers,
                        onClearHistory = vm::clearSearchHistory,
                        onSyncContacts = { vm.syncHashedContacts(context) },
                        onStartChat = { uid ->
                            vm.startDirectChatWith(uid) { showSearch = false }
                        },
                        onBack = { showSearch = false }
                    )
                }

                viewingStatus?.let { status ->
                    StatusViewerOverlay(status = status, onClose = { viewingStatus = null })
                }

                state.viewerMediaUrl?.let { url ->
                    MediaViewerOverlay(url = url, caption = state.viewerCaption, onClose = vm::closeMediaViewer)
                }

                state.activeCall?.let { call ->
                    ActiveCallOverlay(
                        call = call,
                        onAccept = vm::acceptIncomingCall,
                        onEnd = vm::endActiveCall,
                        onToggleMute = vm::toggleCallMute,
                        onToggleSpeaker = vm::toggleCallSpeaker,
                        onToggleVideo = vm::toggleCallVideo,
                        onSwitchCamera = vm::switchCallCamera
                    )
                }
            }
        }
    }
}
