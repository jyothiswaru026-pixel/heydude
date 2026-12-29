package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.model.ChatMessage
import com.example.data.model.ConversationSummary
import com.example.ui.components.AvatarCircle
import com.example.ui.components.ReadReceiptIcon
import com.example.ui.components.WaveformBarView
import com.example.ui.theme.BrandError
import com.example.ui.theme.LocalHeyDudeColors
import com.example.util.TimeUtils
import com.example.util.VoicePlayerManager
import com.example.util.VoiceRecorderManager
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ConversationScreen(
    conversation: ConversationSummary,
    myUserId: String,
    messages: List<ChatMessage>,
    isLoadingMessages: Boolean,
    replyTarget: ChatMessage?,
    editTarget: ChatMessage?,
    onBack: () -> Unit,
    onSendText: (String) -> Unit,
    onSendMedia: (bucket: String, type: String, bytes: ByteArray, fileName: String, mime: String, durationMs: Int?, waveform: List<Float>) -> Unit,
    onSendLocation: (Double, Double) -> Unit,
    onReact: (messageId: String, emoji: String) -> Unit,
    onSetReply: (ChatMessage?) -> Unit,
    onSetEdit: (ChatMessage?) -> Unit,
    onDeleteForEveryone: (String) -> Unit,
    onStar: (String) -> Unit,
    onOpenMedia: (String, String?) -> Unit,
    onStartCall: (String) -> Unit,
    onBlockPeer: (String) -> Unit,
    onReportPeer: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val extra = LocalHeyDudeColors.current
    val listState = rememberLazyListState()
    var inputText by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showEmojiRow by remember { mutableStateOf(false) }
    var selectedMsg by remember { mutableStateOf<ChatMessage?>(null) }

    // Real voice recording & playback
    val recorder = remember { VoiceRecorderManager(context) }
    val player = remember { VoicePlayerManager() }
    var isRecording by remember { mutableStateOf(false) }
    var isRecordPaused by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableIntStateOf(0) }
    var liveWave by remember { mutableStateOf<List<Float>>(emptyList()) }
    var playingMsgId by remember { mutableStateOf<String?>(null) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var playbackProgress by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        onDispose {
            recorder.stopAndCancel()
            player.stop()
        }
    }

    LaunchedEffect(editTarget?.id) {
        if (editTarget != null) {
            inputText = editTarget.body.orEmpty()
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LaunchedEffect(isRecording, isRecordPaused) {
        if (isRecording && !isRecordPaused) {
            while (isRecording && !isRecordPaused) {
                delay(200L)
                recorder.sampleAmplitude()
                liveWave = recorder.waveformSamples.toList()
                if (liveWave.size % 5 == 0) recordSeconds++
            }
        }
    }

    LaunchedEffect(playingMsgId) {
        while (playingMsgId != null) {
            playbackProgress = player.progress()
            delay(150L)
        }
    }

    // Zero-permission Photo Picker & SAF Document Picker
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            if (bytes != null) {
                onSendMedia("chat-media", "image", bytes, "photo_${System.currentTimeMillis()}.jpg", mime, null, emptyList())
            }
        }
    }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            val mime = context.contentResolver.getType(uri) ?: "application/pdf"
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
            if (bytes != null) {
                onSendMedia("documents", "document", bytes, name, mime, null, emptyList())
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val f = recorder.start()
            if (f != null) {
                isRecording = true
                isRecordPaused = false
                recordSeconds = 0
                liveWave = emptyList()
            }
        } else {
            Toast.makeText(context, "Microphone permission is required for voice notes", Toast.LENGTH_SHORT).show()
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val loc = runCatching {
                lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            }.getOrNull()
            if (loc != null) {
                onSendLocation(loc.latitude, loc.longitude)
            } else {
                Toast.makeText(context, "Location unavailable right now. Please enable GPS.", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(extra.chatCanvas)
    ) {
        // Blue Top Bar matching reference screen
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = extra.headerContent)
                }
                AvatarCircle(
                    name = conversation.title,
                    imageUrl = conversation.avatarSignedUrl,
                    size = 40.dp,
                    isGroup = conversation.type != "direct"
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = conversation.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = extra.headerContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            conversation.type != "direct" -> "Group conversation"
                            conversation.peerOnline -> "online"
                            !conversation.peerLastSeen.isNullOrBlank() -> "last seen ${TimeUtils.formatRelative(conversation.peerLastSeen)}"
                            else -> "hey Dude"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.headerContent.copy(alpha = 0.85f)
                    )
                }
                if (conversation.peerUserId != null) {
                    IconButton(onClick = { onStartCall("video") }, modifier = Modifier.testTag("video_call_button")) {
                        Icon(Icons.Filled.Videocam, contentDescription = "Video call", tint = extra.headerContent)
                    }
                    IconButton(onClick = { onStartCall("voice") }, modifier = Modifier.testTag("voice_call_button")) {
                        Icon(Icons.Filled.Call, contentDescription = "Voice call", tint = extra.headerContent)
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Options", tint = extra.headerContent)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        if (conversation.peerUserId != null) {
                            DropdownMenuItem(
                                text = { Text("Block user") },
                                leadingIcon = { Icon(Icons.Filled.Block, contentDescription = null) },
                                onClick = { menuExpanded = false; onBlockPeer(conversation.peerUserId) }
                            )
                            DropdownMenuItem(
                                text = { Text("Report user") },
                                leadingIcon = { Icon(Icons.Filled.Report, contentDescription = null) },
                                onClick = { menuExpanded = false; onReportPeer(conversation.peerUserId) }
                            )
                        }
                    }
                }
            }
        }

        // Messages List
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (isLoadingMessages && messages.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (messages.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.Center).padding(32.dp)
                ) {
                    Text(
                        text = "Say hey! Messages sync in real time with Supabase.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val isMine = msg.senderId == myUserId
                        if (msg.type == "system") {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                ) {
                                    Text(
                                        text = msg.body.orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        } else {
                            MessageBubble(
                                message = msg,
                                isMine = isMine,
                                isPlaying = playingMsgId == msg.id,
                                playProgress = if (playingMsgId == msg.id) playbackProgress else 0f,
                                playbackSpeed = playbackSpeed,
                                onLongClick = { selectedMsg = msg },
                                onOpenMedia = { url -> onOpenMedia(url, msg.body) },
                                onTogglePlay = {
                                    val src = msg.mediaSignedUrl ?: return@MessageBubble
                                    if (playingMsgId == msg.id) {
                                        player.stop()
                                        playingMsgId = null
                                        playbackProgress = 0f
                                    } else {
                                        playingMsgId = msg.id
                                        player.play(msg.id, src, playbackSpeed) {
                                            playingMsgId = null
                                            playbackProgress = 0f
                                        }
                                    }
                                },
                                onCycleSpeed = {
                                    playbackSpeed = when (playbackSpeed) {
                                        1f -> 1.5f
                                        1.5f -> 2f
                                        else -> 1f
                                    }
                                    player.setSpeed(playbackSpeed)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Quick emoji strip
        if (showEmojiRow) {
            Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("😀", "😂", "❤️", "👍", "🔥", "🎉", "🙏", "😎").forEach { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 24.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { inputText += emoji }
                                .padding(6.dp)
                        )
                    }
                }
            }
        }

        // Reply / Edit preview bar
        if (replyTarget != null || editTarget != null) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (editTarget != null) Icons.Filled.Edit else Icons.AutoMirrored.Filled.Reply,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (editTarget != null) "Editing message" else (replyTarget?.body ?: replyTarget?.type.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onSetReply(null); onSetEdit(null); inputText = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Bottom Composer or Live Voice Recorder Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isRecording) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier.weight(1f).height(52.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            recorder.stopAndCancel()
                            isRecording = false
                            recordSeconds = 0
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Cancel recording", tint = BrandError)
                        }
                        Text(
                            text = TimeUtils.formatDuration(recordSeconds),
                            style = MaterialTheme.typography.titleMedium,
                            color = BrandError
                        )
                        Spacer(Modifier.width(8.dp))
                        WaveformBarView(
                            amplitudes = liveWave,
                            progress = 1f,
                            activeColor = MaterialTheme.colorScheme.primary,
                            inactiveColor = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            if (isRecordPaused) {
                                recorder.resume(); isRecordPaused = false
                            } else {
                                recorder.pause(); isRecordPaused = true
                            }
                        }) {
                            Icon(
                                imageVector = if (isRecordPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = if (isRecordPaused) "Resume" else "Pause"
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(50.dp).clip(CircleShape).clickable {
                        val file = recorder.stopAndGetFile()
                        val duration = recordSeconds * 1000
                        val waveCopy = liveWave.toList()
                        isRecording = false
                        recordSeconds = 0
                        if (file != null) {
                            onSendMedia(
                                "voice-messages",
                                "voice",
                                file.readBytes(),
                                file.name,
                                "audio/mp4",
                                duration,
                                waveCopy
                            )
                            file.delete()
                        }
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send voice message", tint = Color.White)
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showEmojiRow = !showEmojiRow }) {
                            Icon(
                                Icons.Filled.EmojiEmotions,
                                contentDescription = "Emoji",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = { Text("Type a message…") },
                            maxLines = 4,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_input_field")
                        )
                        IconButton(onClick = { showAttachSheet = true }, modifier = Modifier.testTag("attach_button")) {
                            Icon(
                                Icons.Filled.AttachFile,
                                contentDescription = "Attach file",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (inputText.isBlank()) {
                            IconButton(onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }) {
                                Icon(
                                    Icons.Filled.CameraAlt,
                                    contentDescription = "Send photo",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (inputText.isNotBlank()) {
                                onSendText(inputText)
                                inputText = ""
                                showEmojiRow = false
                            } else {
                                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    val f = recorder.start()
                                    if (f != null) {
                                        isRecording = true
                                        isRecordPaused = false
                                        recordSeconds = 0
                                        liveWave = emptyList()
                                    }
                                } else {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                        .testTag("send_or_mic_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (inputText.isNotBlank()) Icons.AutoMirrored.Filled.Send else Icons.Filled.Mic,
                            contentDescription = if (inputText.isNotBlank()) "Send" else "Record voice message",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                AttachChoice("Gallery", Icons.Filled.Image, Color(0xFF1769E8)) {
                    showAttachSheet = false
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                AttachChoice("Document", Icons.Filled.Description, Color(0xFF6D28D9)) {
                    showAttachSheet = false
                    docPicker.launch(arrayOf("application/pdf", "text/plain", "application/msword"))
                }
                AttachChoice("Location", Icons.Filled.LocationOn, Color(0xFF0F9D6B)) {
                    showAttachSheet = false
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                        val loc = runCatching {
                            lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                                ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                        }.getOrNull()
                        if (loc != null) onSendLocation(loc.latitude, loc.longitude)
                    } else {
                        locationPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    selectedMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { selectedMsg = null },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("👍", "❤️", "😂", "😮", "🙏", "🔥").forEach { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 24.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    onReact(msg.id, emoji)
                                    selectedMsg = null
                                }
                                .padding(4.dp)
                        )
                    }
                }
            },
            text = {
                Column {
                    ActionRow("Reply", Icons.AutoMirrored.Filled.Reply) { onSetReply(msg); selectedMsg = null }
                    if (!msg.body.isNullOrBlank()) {
                        ActionRow("Copy", Icons.Filled.ContentCopy) {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("message", msg.body))
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                            selectedMsg = null
                        }
                    }
                    ActionRow("Star message", Icons.Filled.Star) { onStar(msg.id); selectedMsg = null }
                    if (msg.senderId == myUserId && !msg.deletedForEveryone && msg.type == "text") {
                        ActionRow("Edit", Icons.Filled.Edit) { onSetEdit(msg); selectedMsg = null }
                    }
                    if (msg.senderId == myUserId && !msg.deletedForEveryone) {
                        ActionRow("Delete for everyone", Icons.Filled.Delete, tint = BrandError) {
                            onDeleteForEveryone(msg.id); selectedMsg = null
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedMsg = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun AttachChoice(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Surface(shape = CircleShape, color = color.copy(alpha = 0.14f), modifier = Modifier.size(58.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ActionRow(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = tint, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMine: Boolean,
    isPlaying: Boolean,
    playProgress: Float,
    playbackSpeed: Float,
    onLongClick: () -> Unit,
    onOpenMedia: (String) -> Unit,
    onTogglePlay: () -> Unit,
    onCycleSpeed: () -> Unit
) {
    val extra = LocalHeyDudeColors.current
    val bubbleColor = if (isMine) extra.outgoingBubble else extra.incomingBubble
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isMine) 18.dp else 4.dp,
        bottomEnd = if (isMine) 4.dp else 18.dp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .shadow(1.dp, shape)
                .clip(shape)
                .background(bubbleColor)
                .combinedClickable(onClick = {}, onLongClick = onLongClick)
                .padding(horizontal = if (message.type == "image") 4.dp else 12.dp, vertical = if (message.type == "image") 4.dp else 8.dp)
        ) {
            Column {
                when {
                    message.deletedForEveryone -> {
                        Text(
                            text = "This message was deleted",
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    message.type == "image" && !message.mediaSignedUrl.isNullOrBlank() -> {
                        Box(modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { onOpenMedia(message.mediaSignedUrl) }) {
                            AsyncImage(
                                model = message.mediaSignedUrl,
                                contentDescription = "Photo message",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(190.dp)
                            )
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(TimeUtils.formatClockOnly(message.createdAt), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    if (isMine) {
                                        Spacer(Modifier.width(4.dp))
                                        ReadReceiptIcon(message.receiptStatus)
                                    }
                                }
                            }
                        }
                    }
                    message.type == "voice" -> {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(236.dp)) {
                            IconButton(onClick = onTogglePlay) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlaying) "Stop" else "Play voice message",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                WaveformBarView(
                                    amplitudes = message.waveform,
                                    progress = playProgress,
                                    activeColor = MaterialTheme.colorScheme.primary,
                                    inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        TimeUtils.formatDurationMs(message.durationMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "${playbackSpeed}x",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { onCycleSpeed() }
                                    )
                                }
                            }
                        }
                    }
                    message.type == "document" -> {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                            Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(message.fileName ?: "Document", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    message.type == "location" -> {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Location: ${"%.4f".format(message.latitude ?: 0.0)}, ${"%.4f".format(message.longitude ?: 0.0)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = message.body.orEmpty(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isMine) extra.outgoingText else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (message.type != "image" || message.deletedForEveryone) {
                    Spacer(Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (message.editedAt != null) {
                            Text("edited • ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = TimeUtils.formatClockOnly(message.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isMine && !message.deletedForEveryone) {
                            Spacer(Modifier.width(4.dp))
                            ReadReceiptIcon(message.receiptStatus)
                        }
                    }
                }
            }
        }

        if (message.reactions.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.dp,
                modifier = Modifier.padding(top = 2.dp, start = 8.dp, end = 8.dp)
            ) {
                Text(
                    text = message.reactions.joinToString(" ") { it.emoji },
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}
