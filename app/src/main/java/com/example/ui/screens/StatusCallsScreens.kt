package com.example.ui.screens

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.config.SupabaseConfig
import com.example.data.model.ActiveCallState
import com.example.data.model.CallRecord
import com.example.data.model.ConversationSummary
import com.example.data.model.Profile
import com.example.data.model.StatusItem
import com.example.ui.components.AvatarCircle
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusBadgePill
import com.example.ui.theme.BrandError
import com.example.ui.theme.BrandSuccess
import com.example.ui.theme.LocalHeyDudeColors
import com.example.util.TimeUtils
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusUpdatesScreen(
    myProfile: Profile,
    statuses: List<StatusItem>,
    onPostTextStatus: (String, String, String) -> Unit,
    onPostImageStatus: (ByteArray, String, String, String) -> Unit,
    onViewStatus: (StatusItem) -> Unit,
    onSearch: () -> Unit
) {
    val context = LocalContext.current
    val extra = LocalHeyDudeColors.current
    var showComposer by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var bgHex by remember { mutableStateOf("#1769E8") }
    var privacy by remember { mutableStateOf("contacts") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            if (bytes != null) onPostImageStatus(bytes, mime, statusText, privacy)
        }
    }

    val myStatuses = remember(statuses) { statuses.filter { it.userId == myProfile.id } }
    val recentUnseen = remember(statuses) { statuses.filter { it.userId != myProfile.id && !it.isViewed } }
    val viewed = remember(statuses) { statuses.filter { it.userId != myProfile.id && it.isViewed } }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Status", style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), color = extra.headerContent, modifier = Modifier.weight(1f))
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search", tint = extra.headerContent)
                    }
                }
            }

            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                item {
                    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showComposer = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("my_status_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                AvatarCircle(name = myProfile.fullName, imageUrl = myProfile.avatarSignedUrl, size = 54.dp)
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.BottomEnd).size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.Add, contentDescription = "Add status", tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("My Status", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (myStatuses.isEmpty()) "Tap to add status (expires in 24h)" else "${myStatuses.size} active update(s) • Tap to add more",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = extra.divider)
                }

                if (recentUnseen.isNotEmpty()) {
                    item {
                        Text(
                            "Recent Updates",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                    items(recentUnseen, key = { it.id }) { status ->
                        StatusListRow(status, extra.statusRingUnseen) { onViewStatus(status) }
                    }
                }

                if (viewed.isNotEmpty()) {
                    item {
                        Text(
                            "Viewed Updates",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                    items(viewed, key = { it.id }) { status ->
                        StatusListRow(status, extra.statusRingSeen) { onViewStatus(status) }
                    }
                }

                if (recentUnseen.isEmpty() && viewed.isEmpty()) {
                    item {
                        EmptyStateView(
                            icon = Icons.Filled.Image,
                            title = "Share a 24-hour update",
                            subtitle = "Post a text or photo status visible only to your selected privacy audience.",
                            actionLabel = "Create Status",
                            onAction = { showComposer = true },
                            modifier = Modifier.padding(top = 36.dp)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FloatingActionButton(
                onClick = { showComposer = true },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Filled.Edit, contentDescription = "Post text status", modifier = Modifier.size(20.dp))
            }
            FloatingActionButton(
                onClick = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                shape = CircleShape
            ) {
                Icon(Icons.Filled.Image, contentDescription = "Post photo status")
            }
        }
    }

    if (showComposer) {
        ModalBottomSheet(onDismissRequest = { showComposer = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text("Create 24-hour Status", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = statusText,
                    onValueChange = { statusText = it.take(300) },
                    placeholder = { Text("What's on your mind?") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text("Background Color", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("#1769E8", "#0F9D6B", "#6D28D9", "#E5484D", "#0F172A").forEach { hex ->
                        val c = Color(android.graphics.Color.parseColor(hex))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(if (bgHex == hex) 3.dp else 0.dp, Color.White, CircleShape)
                                .clickable { bgHex = hex }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Privacy", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("contacts" to "Contacts", "everyone" to "Everyone", "only_selected" to "Selected").forEach { (key, label) ->
                        OutlinedButton(
                            onClick = { privacy = key },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                label,
                                color = if (privacy == key) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (privacy == key) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        onPostTextStatus(statusText, bgHex, privacy)
                        statusText = ""
                        showComposer = false
                    },
                    enabled = statusText.isNotBlank(),
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("Post Status")
                }
            }
        }
    }
}

@Composable
private fun StatusListRow(status: StatusItem, ringColor: Color, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarCircle(name = status.userName, imageUrl = status.userAvatarUrl, size = 50.dp, ringColor = ringColor)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(status.userName, style = MaterialTheme.typography.titleMedium)
                Text(TimeUtils.formatRelative(status.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun StatusViewerOverlay(status: StatusItem, onClose: () -> Unit) {
    BackHandler { onClose() }
    val bgColor = runCatching { Color(android.graphics.Color.parseColor(status.backgroundHex)) }.getOrDefault(Color(0xFF1769E8))
    var progress by remember { mutableStateOf(0f) }

    LaunchedEffect(status.id) {
        progress = 0f
        while (progress < 1f) {
            delay(50L)
            progress += 0.01f
        }
        onClose()
    }

    Box(modifier = Modifier.fillMaxSize().background(if (status.type == "image") Color.Black else bgColor)) {
        if (status.type == "image" && !status.mediaSignedUrl.isNullOrBlank()) {
            AsyncImage(
                model = status.mediaSignedUrl,
                contentDescription = status.caption,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = status.caption,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(32.dp)
            )
        }

        Column(modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(12.dp)) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarCircle(name = status.userName, imageUrl = status.userAvatarUrl, size = 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(status.userName, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Text(TimeUtils.formatRelative(status.createdAt), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Close status", tint = Color.White)
                }
            }
        }
        if (status.type == "image" && status.caption.isNotBlank()) {
            Text(
                text = status.caption,
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp)
            )
        }
    }
}

@Composable
fun CommunitiesScreen(
    groups: List<ConversationSummary>,
    onOpenGroup: (ConversationSummary) -> Unit,
    onCreateGroup: () -> Unit
) {
    val extra = LocalHeyDudeColors.current
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Communities", style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), color = extra.headerContent)
            }
        }

        if (groups.isEmpty()) {
            EmptyStateView(
                icon = Icons.Filled.Groups,
                title = "Bring your groups together",
                subtitle = "Create communities and group spaces for family, work, and clubs with admin permissions and announcements.",
                actionLabel = "Create Group",
                onAction = onCreateGroup,
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(groups, key = { it.id }) { g ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth().clickable { onOpenGroup(g) }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            AvatarCircle(name = g.title, imageUrl = g.avatarSignedUrl, size = 50.dp, isGroup = true)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(g.title, style = MaterialTheme.typography.titleMedium)
                                Text(g.description ?: g.lastMessagePreview.ifBlank { "Group conversation" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CallsScreen(
    calls: List<CallRecord>,
    onStartCall: (peerUserId: String, peerName: String, peerAvatar: String?, convId: String?, callType: String) -> Unit,
    onNewCallSearch: () -> Unit
) {
    val extra = LocalHeyDudeColors.current
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Calls", style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), color = extra.headerContent, modifier = Modifier.weight(1f))
                    IconButton(onClick = onNewCallSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search contacts to call", tint = extra.headerContent)
                    }
                }
            }

            if (calls.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.Call,
                    title = "No recent calls",
                    subtitle = "Start a voice or video call from any conversation. Call signaling runs over Supabase Realtime.",
                    actionLabel = "Find Contact",
                    onAction = onNewCallSearch,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(calls, key = { it.id }) { call ->
                        val isMissed = call.direction == "missed"
                        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarCircle(name = call.peerName, imageUrl = call.peerAvatarUrl, size = 50.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        call.peerName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (isMissed) BrandError else MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = when (call.direction) {
                                                "missed" -> Icons.AutoMirrored.Filled.CallMissed
                                                "outgoing" -> Icons.AutoMirrored.Filled.CallMade
                                                else -> Icons.AutoMirrored.Filled.CallReceived
                                            },
                                            contentDescription = call.direction,
                                            tint = if (isMissed) BrandError else BrandSuccess,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            "${call.direction.replaceFirstChar { it.uppercase() }} • ${TimeUtils.formatDuration(call.durationSeconds)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isMissed) BrandError else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (call.peerUserId != null) {
                                    IconButton(onClick = { onStartCall(call.peerUserId, call.peerName, call.peerAvatarUrl, call.conversationId, call.callType) }) {
                                        Icon(
                                            imageVector = if (call.callType == "video") Icons.Filled.Videocam else Icons.Filled.Call,
                                            contentDescription = "Call again",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = extra.divider.copy(alpha = 0.6f), modifier = Modifier.padding(start = 78.dp))
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onNewCallSearch,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 18.dp)
        ) {
            Icon(Icons.Filled.Dialpad, contentDescription = "Start new call")
        }
    }
}

@Composable
fun ActiveCallOverlay(
    call: ActiveCallState,
    onAccept: () -> Unit,
    onEnd: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleVideo: () -> Unit,
    onSwitchCamera: () -> Unit
) {
    val context = LocalContext.current
    DisposableEffect(call.isSpeakerOn, call.isMuted) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        runCatching {
            am?.isSpeakerphoneOn = call.isSpeakerOn
            am?.isMicrophoneMute = call.isMuted
        }
        onDispose { }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0F1E3A), Color(0xFF091224), Color(0xFF050A14)))
            )
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 48.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StatusBadgePill(
                text = if (SupabaseConfig.isTurnConfigured) "Signaling + TURN Ready" else "Signaling Active (TURN pending)",
                color = if (SupabaseConfig.isTurnConfigured) BrandSuccess else Color(0xFFFBBF24)
            )
            Spacer(Modifier.height(28.dp))
            AvatarCircle(name = call.peerName, imageUrl = call.peerAvatarUrl, size = 112.dp)
            Spacer(Modifier.height(18.dp))
            Text(call.peerName, color = Color.White, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (call.elapsedSeconds > 0) TimeUtils.formatDuration(call.elapsedSeconds) else call.status.replaceFirstChar { it.uppercase() },
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "SDP/ICE signaling is persisted via Supabase calls & call_signals. Live cross-network media streams require native libwebrtc + TURN server.",
                color = Color.White.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 44.dp, start = 20.dp, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (call.isIncoming && call.status == "ringing") {
                Surface(shape = CircleShape, color = BrandError, modifier = Modifier.size(64.dp).clip(CircleShape).clickable { onEnd() }) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CallEnd, contentDescription = "Decline call", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
                Spacer(Modifier.width(36.dp))
                Surface(shape = CircleShape, color = BrandSuccess, modifier = Modifier.size(64.dp).clip(CircleShape).clickable { onAccept() }) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Call, contentDescription = "Accept call", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
            } else {
                CallControlCircle(if (call.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic, "Mute", call.isMuted, onToggleMute)
                CallControlCircle(Icons.AutoMirrored.Filled.VolumeUp, "Speaker", call.isSpeakerOn, onToggleSpeaker)
                Surface(shape = CircleShape, color = BrandError, modifier = Modifier.size(64.dp).clip(CircleShape).clickable { onEnd() }) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CallEnd, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
                CallControlCircle(if (call.isVideoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff, "Video", call.isVideoEnabled, onToggleVideo)
                CallControlCircle(Icons.Filled.Cameraswitch, "Switch camera", false, onSwitchCamera)
            }
        }
    }
}

@Composable
private fun CallControlCircle(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (active) Color.White else Color.White.copy(alpha = 0.2f),
        modifier = Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = desc, tint = if (active) Color(0xFF0F172A) else Color.White, modifier = Modifier.size(22.dp))
        }
    }
}
