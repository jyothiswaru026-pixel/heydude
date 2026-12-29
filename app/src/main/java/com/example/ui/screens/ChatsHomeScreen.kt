package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConversationSummary
import com.example.data.model.Profile
import com.example.data.model.StatusItem
import com.example.ui.components.AvatarCircle
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.LocalHeyDudeColors
import com.example.util.TimeUtils

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsHomeScreen(
    myProfile: Profile,
    conversations: List<ConversationSummary>,
    statuses: List<StatusItem>,
    onOpenConversation: (ConversationSummary) -> Unit,
    onTogglePin: (ConversationSummary) -> Unit,
    onToggleArchive: (ConversationSummary) -> Unit,
    onNewChat: () -> Unit,
    onNewGroup: () -> Unit,
    onSearch: () -> Unit,
    onOpenStatusComposer: () -> Unit,
    onViewStatus: (StatusItem) -> Unit,
    onSwitchToUpdates: () -> Unit,
    onSwitchToCalls: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit
) {
    val extra = LocalHeyDudeColors.current
    var selectedSubTab by remember { mutableStateOf(0) } // 0 = Chats, 1 = Groups
    var menuExpanded by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var contextConv by remember { mutableStateOf<ConversationSummary?>(null) }

    val displayed = remember(conversations, selectedSubTab, showArchived) {
        conversations.filter { conv ->
            val matchesArchive = if (showArchived) conv.isArchived else !conv.isArchived
            val matchesTab = if (selectedSubTab == 1) conv.type == "group" || conv.type == "community" else true
            matchesArchive && matchesTab
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Vibrant blue header matching the reference Chats screen
            Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showArchived) "Archived" else "hey Dude",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = extra.headerContent,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onSearch, modifier = Modifier.testTag("home_search_button")) {
                            Icon(Icons.Filled.Search, contentDescription = "Search", tint = extra.headerContent)
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.testTag("home_menu_button")) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = extra.headerContent)
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("New group") },
                                    leadingIcon = { Icon(Icons.Filled.GroupAdd, contentDescription = null) },
                                    onClick = { menuExpanded = false; onNewGroup() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (showArchived) "Show active chats" else "Archived chats") },
                                    leadingIcon = { Icon(Icons.Filled.Archive, contentDescription = null) },
                                    onClick = { menuExpanded = false; showArchived = !showArchived }
                                )
                                DropdownMenuItem(
                                    text = { Text("Refresh") },
                                    leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                    onClick = { menuExpanded = false; onRefresh() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    onClick = { menuExpanded = false; onOpenSettings() }
                                )
                            }
                        }
                    }

                    // Header sub-tabs matching reference image: Chats | Groups | Updates | Calls
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        listOf("Chats", "Groups", "Updates", "Calls").forEachIndexed { idx, label ->
                            val isSelected = idx == selectedSubTab
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                    .clickable {
                                        when (idx) {
                                            0, 1 -> selectedSubTab = idx
                                            2 -> onSwitchToUpdates()
                                            3 -> onSwitchToCalls()
                                        }
                                    }
                                    .padding(top = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 14.sp
                                    ),
                                    color = if (isSelected) extra.headerContent else extra.headerContent.copy(alpha = 0.72f),
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.75f)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                        .background(if (isSelected) extra.headerContent else Color.Transparent)
                                )
                            }
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                // Horizontal Stories / Status strip directly below header (matching reference!)
                if (!showArchived && selectedSubTab == 0) {
                    item {
                        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                item {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(66.dp)
                                            .clickable { onOpenStatusComposer() }
                                            .testTag("my_status_strip_item")
                                    ) {
                                        Box {
                                            AvatarCircle(
                                                name = myProfile.fullName,
                                                imageUrl = myProfile.avatarSignedUrl,
                                                size = 56.dp,
                                                ringColor = MaterialTheme.colorScheme.primary
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(22.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Filled.Add, contentDescription = "Add status", tint = Color.White, modifier = Modifier.size(14.dp))
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = "My Status",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                items(statuses.filter { it.userId != myProfile.id }.take(12), key = { it.id }) { status ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(66.dp)
                                            .clickable { onViewStatus(status) }
                                    ) {
                                        AvatarCircle(
                                            name = status.userName,
                                            imageUrl = status.userAvatarUrl,
                                            size = 56.dp,
                                            ringColor = if (status.isViewed) extra.statusRingSeen else extra.statusRingUnseen
                                        )
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = status.userName.substringBefore(" "),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = extra.divider)
                    }
                }

                if (displayed.isEmpty()) {
                    item {
                        EmptyStateView(
                            icon = if (selectedSubTab == 1) Icons.Filled.GroupAdd else Icons.AutoMirrored.Filled.Chat,
                            title = if (selectedSubTab == 1) "No groups yet" else if (showArchived) "No archived chats" else "Start a conversation",
                            subtitle = if (selectedSubTab == 1) {
                                "Create a group to chat, share photos, and stay coordinated in real time."
                            } else {
                                "Find registered hey Dude friends by username or synced contacts to send your first real-time message."
                            },
                            actionLabel = if (selectedSubTab == 1) "New Group" else "New Chat",
                            onAction = if (selectedSubTab == 1) onNewGroup else onNewChat,
                            modifier = Modifier.padding(top = 40.dp)
                        )
                    }
                } else {
                    items(displayed, key = { it.id }) { conv ->
                        ConversationRow(
                            conv = conv,
                            onClick = { onOpenConversation(conv) },
                            onLongClick = { contextConv = conv }
                        )
                        HorizontalDivider(
                            color = extra.divider.copy(alpha = 0.65f),
                            modifier = Modifier.padding(start = 82.dp)
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = if (selectedSubTab == 1) onNewGroup else onNewChat,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .testTag("new_chat_fab")
        ) {
            Icon(
                imageVector = if (selectedSubTab == 1) Icons.Filled.GroupAdd else Icons.AutoMirrored.Filled.Chat,
                contentDescription = if (selectedSubTab == 1) "Create group" else "New chat"
            )
        }

        contextConv?.let { target ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { contextConv = null },
                title = { Text(target.title) },
                text = {
                    Column {
                        TextButton(onClick = { onTogglePin(target); contextConv = null }) {
                            Icon(Icons.Filled.PushPin, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text(if (target.isPinned) "Unpin conversation" else "Pin conversation")
                        }
                        TextButton(onClick = { onToggleArchive(target); contextConv = null }) {
                            Icon(Icons.Filled.Archive, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text(if (target.isArchived) "Unarchive conversation" else "Archive conversation")
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { contextConv = null }) { Text("Close") }
                }
            )
        }
    }
}

@Composable
private fun TextButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conv: ConversationSummary,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("conversation_row_${conv.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarCircle(
            name = conv.title,
            imageUrl = conv.avatarSignedUrl,
            size = 52.dp,
            isGroup = conv.type != "direct",
            showOnlineDot = conv.peerOnline && conv.type == "direct"
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = conv.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = TimeUtils.formatShortTime(conv.lastMessageAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (conv.unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = conv.lastMessagePreview.ifBlank { "No messages yet" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (conv.isPinned) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Filled.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (conv.unreadCount > 0) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (conv.unreadCount > 99) "99" else conv.unreadCount.toString(),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }
}
