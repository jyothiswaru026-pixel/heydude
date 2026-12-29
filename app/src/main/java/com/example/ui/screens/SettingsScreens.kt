package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.model.Profile
import com.example.data.preferences.ChatWallpaper
import com.example.data.preferences.FontSizeOption
import com.example.data.preferences.LocalPrefs
import com.example.data.preferences.ThemeMode
import com.example.ui.components.AvatarCircle
import com.example.ui.theme.AccentGreen
import com.example.ui.theme.AccentPurple
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandError
import com.example.ui.theme.LocalHeyDudeColors

enum class SettingsSubPage { NONE, THEME, PRIVACY, NOTIFICATIONS, ACCOUNT }

@Composable
fun SettingsScreen(
    profile: Profile,
    phoneLabel: String,
    prefs: LocalPrefs,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectFontSize: (FontSizeOption) -> Unit,
    onSelectWallpaper: (ChatWallpaper) -> Unit,
    onToggleReadReceipts: (Boolean) -> Unit,
    onSetLastSeenVis: (String) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onToggleVibrate: (Boolean) -> Unit,
    onTogglePreview: (Boolean) -> Unit,
    onToggleEnterToSend: (Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val extra = LocalHeyDudeColors.current
    var subPage by remember { mutableStateOf(SettingsSubPage.NONE) }
    var showQrDialog by remember { mutableStateOf(false) }

    when (subPage) {
        SettingsSubPage.THEME -> {
            ThemePickerScreen(
                prefs = prefs,
                onSelectTheme = onSelectTheme,
                onSelectFontSize = onSelectFontSize,
                onSelectWallpaper = onSelectWallpaper,
                onToggleEnterToSend = onToggleEnterToSend,
                onBack = { subPage = SettingsSubPage.NONE }
            )
            return
        }
        SettingsSubPage.PRIVACY -> {
            PrivacySettingsScreen(
                prefs = prefs,
                onToggleReadReceipts = onToggleReadReceipts,
                onSetLastSeenVis = onSetLastSeenVis,
                onBack = { subPage = SettingsSubPage.NONE }
            )
            return
        }
        SettingsSubPage.NOTIFICATIONS -> {
            NotificationsSettingsScreen(
                prefs = prefs,
                onToggleNotifications = onToggleNotifications,
                onToggleSound = onToggleSound,
                onToggleVibrate = onToggleVibrate,
                onTogglePreview = onTogglePreview,
                onBack = { subPage = SettingsSubPage.NONE }
            )
            return
        }
        SettingsSubPage.ACCOUNT -> {
            AccountSecurityScreen(
                profile = profile,
                phoneLabel = phoneLabel,
                onSignOut = onSignOut,
                onBack = { subPage = SettingsSubPage.NONE }
            )
            return
        }
        SettingsSubPage.NONE -> Unit
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Settings", style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), color = extra.headerContent)
            }
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // Profile card matching reference Settings screen
            item {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { subPage = SettingsSubPage.ACCOUNT }.padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AvatarCircle(name = profile.fullName, imageUrl = profile.avatarSignedUrl, size = 60.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.fullName, style = MaterialTheme.typography.titleLarge)
                            Text(profile.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        IconButton(onClick = { showQrDialog = true }) {
                            Icon(Icons.Filled.QrCode2, contentDescription = "Share profile", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                HorizontalDivider(color = extra.divider)
                Spacer(Modifier.height(8.dp))
            }

            item {
                SettingsRow(Icons.Filled.Key, "Account", "Security, sessions, sign out") { subPage = SettingsSubPage.ACCOUNT }
                SettingsRow(Icons.Filled.Lock, "Privacy", "Last seen, read receipts, blocking") { subPage = SettingsSubPage.PRIVACY }
                SettingsRow(Icons.Filled.Notifications, "Notifications", "Messages, calls, groups") { subPage = SettingsSubPage.NOTIFICATIONS }
                SettingsRow(Icons.Filled.DataUsage, "Storage and data", "Auto-download: ${prefs.mediaAutoDownload.uppercase()}") { subPage = SettingsSubPage.THEME }
                SettingsRow(Icons.Filled.Palette, "Appearance", "Theme: ${prefs.themeMode.label}, font size") { subPage = SettingsSubPage.THEME }
                Spacer(Modifier.height(14.dp))
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSignOut() }.padding(horizontal = 18.dp, vertical = 16.dp).testTag("sign_out_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out", tint = BrandError)
                        Spacer(Modifier.width(16.dp))
                        Text("Sign out", style = MaterialTheme.typography.titleMedium, color = BrandError)
                    }
                }
            }
        }
    }

    if (showQrDialog) {
        AlertDialog(
            onDismissRequest = { showQrDialog = false },
            title = { Text("Share Profile") },
            text = {
                Text("Invite friends to connect with @${profile.username} on hey Dude.")
            },
            confirmButton = {
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Connect with ${profile.fullName} (@${profile.username}) on hey Dude! heydude://invite")
                    }
                    context.startActivity(Intent.createChooser(intent, "Share hey Dude profile"))
                    showQrDialog = false
                }) { Text("Share Link") }
            },
            dismissButton = { TextButton(onClick = { showQrDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(18.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Theme & Appearance Screen matching the attached reference image:
 * Light, Dark, Blue, Purple, Green selectable cards with mini phone preview thumbnails!
 */
@Composable
fun ThemePickerScreen(
    prefs: LocalPrefs,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectFontSize: (FontSizeOption) -> Unit,
    onSelectWallpaper: (ChatWallpaper) -> Unit,
    onToggleEnterToSend: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val extra = LocalHeyDudeColors.current

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = extra.headerContent)
                }
                Text("Theme", style = MaterialTheme.typography.titleLarge, color = extra.headerContent)
            }
        }

        LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(ThemeMode.entries.size) { index ->
                val mode = ThemeMode.entries[index]
                val selected = prefs.themeMode == mode
                val previewBg = when (mode) {
                    ThemeMode.LIGHT -> Color.White
                    ThemeMode.DARK -> Color(0xFF0F172A)
                    ThemeMode.BLUE -> BrandBlue
                    ThemeMode.PURPLE -> AccentPurple
                    ThemeMode.GREEN -> AccentGreen
                }
                val previewBubble = when (mode) {
                    ThemeMode.DARK -> Color(0xFF1E293B)
                    ThemeMode.LIGHT -> Color(0xFFE7F0FE)
                    else -> Color.White.copy(alpha = 0.25f)
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else extra.divider,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectTheme(mode) }
                        .testTag("theme_option_${mode.key}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = { onSelectTheme(mode) })
                        Spacer(Modifier.width(8.dp))
                        Text(mode.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        // Mini chat preview thumbnail matching the reference image
                        Column(
                            modifier = Modifier
                                .size(width = 58.dp, height = 42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(previewBg)
                                .border(1.dp, extra.divider, RoundedCornerShape(10.dp))
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxWidth(0.65f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(previewBubble))
                            Box(modifier = Modifier.align(Alignment.End).fillMaxWidth(0.55f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = if (mode == ThemeMode.DARK) 0.35f else 0.9f)))
                            Box(modifier = Modifier.fillMaxWidth(0.45f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(previewBubble))
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                Text("Font Size", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontSizeOption.entries.forEach { size ->
                        OutlinedButton(onClick = { onSelectFontSize(size) }, shape = RoundedCornerShape(50)) {
                            Text(size.label, fontWeight = if (prefs.fontSize == size) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                Text("Chat Wallpaper", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChatWallpaper.entries.take(3).forEach { wp ->
                        OutlinedButton(onClick = { onSelectWallpaper(wp) }, shape = RoundedCornerShape(50)) {
                            Text(wp.label, fontWeight = if (prefs.wallpaper == wp) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enter is send", style = MaterialTheme.typography.titleMedium)
                        Text("Send messages using the keyboard Enter key", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = prefs.enterToSend, onCheckedChange = onToggleEnterToSend)
                }
            }
        }
    }
}

@Composable
private fun PrivacySettingsScreen(
    prefs: LocalPrefs,
    onToggleReadReceipts: (Boolean) -> Unit,
    onSetLastSeenVis: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val extra = LocalHeyDudeColors.current
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = extra.headerContent) }
                Text("Privacy", style = MaterialTheme.typography.titleLarge, color = extra.headerContent)
            }
        }
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Read receipts", style = MaterialTheme.typography.titleMedium)
                    Text("Show blue double-ticks when you read messages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = prefs.readReceiptsEnabled, onCheckedChange = onToggleReadReceipts)
            }
            HorizontalDivider()
            Text("Last seen visibility", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("everyone" to "Everyone", "contacts" to "Contacts", "nobody" to "Nobody").forEach { (k, label) ->
                    OutlinedButton(onClick = { onSetLastSeenVis(k) }, shape = RoundedCornerShape(50)) {
                        Text(label, fontWeight = if (prefs.lastSeenVisibility == k) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationsSettingsScreen(
    prefs: LocalPrefs,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onToggleVibrate: (Boolean) -> Unit,
    onTogglePreview: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val extra = LocalHeyDudeColors.current
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onToggleNotifications(granted)
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = extra.headerContent) }
                Text("Notifications", style = MaterialTheme.typography.titleLarge, color = extra.headerContent)
            }
        }
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToggleSettingRow("Push notifications", "Receive alerts for new messages & calls", prefs.notificationsEnabled) { enable ->
                if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    onToggleNotifications(enable)
                }
            }
            ToggleSettingRow("Notification sound", "Play tone for incoming messages", prefs.notificationSound, onToggleSound)
            ToggleSettingRow("Vibration", "Vibrate on new messages and calls", prefs.notificationVibrate, onToggleVibrate)
            ToggleSettingRow("Message previews", "Show sender text inside notification shade", prefs.notificationPreview, onTogglePreview)
        }
    }
}

@Composable
private fun ToggleSettingRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AccountSecurityScreen(
    profile: Profile,
    phoneLabel: String,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val extra = LocalHeyDudeColors.current
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = extra.headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = extra.headerContent) }
                Text("Account & Security", style = MaterialTheme.typography.titleLarge, color = extra.headerContent)
            }
        }
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(profile.fullName, style = MaterialTheme.typography.titleMedium)
                    Text("@${profile.username}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Text("Verified phone: ${phoneLabel.ifBlank { "Supabase Auth" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Device Security Status", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "• Sessions encrypted in Android Keystore (AES-256-GCM).\n• Device identity EC (secp256r1) keypair stays strictly on-device; only the public key registers in encryption_devices.\n• Full Signal-protocol Double Ratchet E2EE requires an audited libsignal integration.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onSignOut, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Log out of this device", color = BrandError)
            }
        }
    }
}

@Composable
fun MediaViewerOverlay(url: String, caption: String?, onClose: () -> Unit) {
    BackHandler { onClose() }
    val context = LocalContext.current
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = url,
            contentDescription = caption ?: "Image preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
        Row(
            modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close viewer", tint = Color.White)
            }
            Text("1 / 1", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().fillMaxWidth().padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }
                context.startActivity(Intent.createChooser(intent, "Share media link"))
            }) {
                Icon(Icons.Filled.Share, contentDescription = "Share", tint = Color.White)
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Download, contentDescription = "Close", tint = Color.White)
            }
        }
    }
}
