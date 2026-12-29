package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.ContactMatch
import com.example.ui.components.AvatarCircle
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.LocalHeyDudeColors

/**
 * New Group Screen matching the hey Dude reference image:
 * blue top bar, circular camera placeholder, Group Name (0/25), Add Members with blue checkmarks, Create Group button.
 */
@Composable
fun NewGroupScreen(
    availableContacts: List<ContactMatch>,
    isLoading: Boolean,
    onSearch: (String) -> Unit,
    onCreateGroup: (title: String, description: String, memberIds: List<String>) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val extra = LocalHeyDudeColors.current
    var groupName by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = extra.headerContent)
                }
                Text("New Group", style = MaterialTheme.typography.titleLarge, color = extra.headerContent)
            }
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(88.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = "Group photo",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = groupName,
                onValueChange = { if (it.length <= 25) groupName = it },
                label = { Text("Group Name") },
                singleLine = true,
                supportingText = {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text("${groupName.length}/25")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("group_name_input")
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it; onSearch(it) },
                placeholder = { Text("Search users to add…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Add Members (${selectedIds.size})", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))

            if (availableContacts.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.Contacts,
                    title = "Search for members",
                    subtitle = "Type a name or @username above to add registered hey Dude users."
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(availableContacts, key = { it.userId }) { contact ->
                        val isSelected = selectedIds.contains(contact.userId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isSelected) selectedIds.remove(contact.userId) else selectedIds.add(contact.userId)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarCircle(name = contact.fullName, imageUrl = contact.avatarSignedUrl, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(contact.fullName, style = MaterialTheme.typography.titleMedium)
                                Text("@${contact.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .border(
                                        width = 1.5.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        HorizontalDivider(color = extra.divider.copy(alpha = 0.6f))
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Button(
                onClick = { onCreateGroup(groupName, "", selectedIds.toList()) },
                enabled = !isLoading && groupName.trim().isNotEmpty(),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("create_group_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                } else {
                    Text("Create Group", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun ContactsSearchScreen(
    searchResults: List<ContactMatch>,
    discoveredContacts: List<ContactMatch>,
    recentSearches: List<String>,
    isSearching: Boolean,
    onSearch: (String) -> Unit,
    onClearHistory: () -> Unit,
    onSyncContacts: () -> Unit,
    onStartChat: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val extra = LocalHeyDudeColors.current
    var query by remember { mutableStateOf("") }
    var showConsentDialog by remember { mutableStateOf(false) }

    val contactPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onSyncContacts()
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = extra.headerContent)
                }
                Text("New Chat & Search", style = MaterialTheme.typography.titleLarge, color = extra.headerContent)
            }
        }

        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; onSearch(it) },
                placeholder = { Text("Search by name or @username") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.fillMaxWidth().testTag("global_search_input")
            )
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { showConsentDialog = true },
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Filled.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Contacts")
                }
                OutlinedButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "Join me on hey Dude — Connect. Chat. Share. Together! heydude://invite")
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Invite to hey Dude"))
                    },
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Invite")
                }
            }

            Spacer(Modifier.height(16.dp))

            if (query.isBlank() && recentSearches.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent searches", style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = onClearHistory) { Text("Clear") }
                }
                recentSearches.forEach { term ->
                    Text(
                        text = term,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { query = term; onSearch(term) }
                            .padding(vertical = 8.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            val itemsToShow = if (query.isNotBlank()) searchResults else discoveredContacts
            if (isSearching) {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (itemsToShow.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.Contacts,
                    title = if (query.isNotBlank()) "No users matched \"$query\"" else "Discover hey Dude friends",
                    subtitle = "Search by username or tap Sync Contacts (uses privacy-preserving SHA-256 hashes — raw numbers are never uploaded)."
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(itemsToShow, key = { it.userId }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onStartChat(user.userId) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarCircle(name = user.fullName, imageUrl = user.avatarSignedUrl, size = 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.fullName, style = MaterialTheme.typography.titleMedium)
                                Text("@${user.username} • ${user.about}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                        HorizontalDivider(color = extra.divider.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }

    if (showConsentDialog) {
        AlertDialog(
            onDismissRequest = { showConsentDialog = false },
            title = { Text("Sync Contacts Privately") },
            text = {
                Text("With your permission, hey Dude normalizes phone numbers on your device and sends only one-way SHA-256 hashes to find registered friends. Your address book is never uploaded in plaintext.")
            },
            confirmButton = {
                Button(onClick = {
                    showConsentDialog = false
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                    if (granted) onSyncContacts() else contactPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                }) { Text("Allow & Sync") }
            },
            dismissButton = {
                TextButton(onClick = { showConsentDialog = false }) { Text("Not now") }
            }
        )
    }
}
