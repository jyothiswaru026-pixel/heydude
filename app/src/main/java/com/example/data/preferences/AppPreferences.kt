package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appDataStore by preferencesDataStore(name = "heydude_preferences")

enum class ThemeMode(val key: String, val label: String) {
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    BLUE("blue", "Blue"),
    PURPLE("purple", "Purple"),
    GREEN("green", "Green");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: BLUE
    }
}

enum class FontSizeOption(val key: String, val label: String, val scale: Float) {
    SMALL("small", "Small", 0.92f),
    MEDIUM("medium", "Medium", 1.0f),
    LARGE("large", "Large", 1.12f);

    companion object {
        fun fromKey(key: String?): FontSizeOption = entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}

enum class ChatWallpaper(val key: String, val label: String) {
    DEFAULT("default", "Soft Sky"),
    CLASSIC("classic", "Crisp White"),
    OCEAN("ocean", "Ocean Breeze"),
    MINT("mint", "Mint Mist"),
    SLATE("slate", "Night Slate");

    companion object {
        fun fromKey(key: String?): ChatWallpaper = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

data class LocalPrefs(
    val themeMode: ThemeMode = ThemeMode.BLUE,
    val fontSize: FontSizeOption = FontSizeOption.MEDIUM,
    val wallpaper: ChatWallpaper = ChatWallpaper.DEFAULT,
    val enterToSend: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val notificationSound: Boolean = true,
    val notificationVibrate: Boolean = true,
    val notificationPreview: Boolean = true,
    val readReceiptsEnabled: Boolean = true,
    val lastSeenVisibility: String = "everyone",
    val photoVisibility: String = "everyone",
    val aboutVisibility: String = "everyone",
    val mediaAutoDownload: String = "wifi",
    val recentSearches: List<String> = emptyList()
)

class AppPreferences(private val context: Context) {
    val prefsFlow: Flow<LocalPrefs> = context.appDataStore.data.map { p ->
        LocalPrefs(
            themeMode = ThemeMode.fromKey(p[KEY_THEME]),
            fontSize = FontSizeOption.fromKey(p[KEY_FONT_SIZE]),
            wallpaper = ChatWallpaper.fromKey(p[KEY_WALLPAPER]),
            enterToSend = p[KEY_ENTER_TO_SEND] ?: false,
            notificationsEnabled = p[KEY_NOTIF_ENABLED] ?: true,
            notificationSound = p[KEY_NOTIF_SOUND] ?: true,
            notificationVibrate = p[KEY_NOTIF_VIBRATE] ?: true,
            notificationPreview = p[KEY_NOTIF_PREVIEW] ?: true,
            readReceiptsEnabled = p[KEY_READ_RECEIPTS] ?: true,
            lastSeenVisibility = p[KEY_LAST_SEEN] ?: "everyone",
            photoVisibility = p[KEY_PHOTO_VIS] ?: "everyone",
            aboutVisibility = p[KEY_ABOUT_VIS] ?: "everyone",
            mediaAutoDownload = p[KEY_AUTO_DOWNLOAD] ?: "wifi",
            recentSearches = p[KEY_RECENT_SEARCHES]?.toList()?.sorted() ?: emptyList()
        )
    }

    suspend fun setTheme(mode: ThemeMode) = context.appDataStore.edit { it[KEY_THEME] = mode.key }
    suspend fun setFontSize(size: FontSizeOption) = context.appDataStore.edit { it[KEY_FONT_SIZE] = size.key }
    suspend fun setWallpaper(wp: ChatWallpaper) = context.appDataStore.edit { it[KEY_WALLPAPER] = wp.key }
    suspend fun setEnterToSend(v: Boolean) = context.appDataStore.edit { it[KEY_ENTER_TO_SEND] = v }
    suspend fun setNotificationsEnabled(v: Boolean) = context.appDataStore.edit { it[KEY_NOTIF_ENABLED] = v }
    suspend fun setNotificationSound(v: Boolean) = context.appDataStore.edit { it[KEY_NOTIF_SOUND] = v }
    suspend fun setNotificationVibrate(v: Boolean) = context.appDataStore.edit { it[KEY_NOTIF_VIBRATE] = v }
    suspend fun setNotificationPreview(v: Boolean) = context.appDataStore.edit { it[KEY_NOTIF_PREVIEW] = v }
    suspend fun setReadReceipts(v: Boolean) = context.appDataStore.edit { it[KEY_READ_RECEIPTS] = v }
    suspend fun setLastSeenVisibility(v: String) = context.appDataStore.edit { it[KEY_LAST_SEEN] = v }
    suspend fun setPhotoVisibility(v: String) = context.appDataStore.edit { it[KEY_PHOTO_VIS] = v }
    suspend fun setAboutVisibility(v: String) = context.appDataStore.edit { it[KEY_ABOUT_VIS] = v }
    suspend fun setMediaAutoDownload(v: String) = context.appDataStore.edit { it[KEY_AUTO_DOWNLOAD] = v }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        context.appDataStore.edit { p ->
            val current = p[KEY_RECENT_SEARCHES]?.toMutableSet() ?: mutableSetOf()
            current.add(clean)
            p[KEY_RECENT_SEARCHES] = current.take(10).toSet()
        }
    }

    suspend fun clearRecentSearches() {
        context.appDataStore.edit { it.remove(KEY_RECENT_SEARCHES) }
    }

    private companion object {
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_FONT_SIZE = stringPreferencesKey("font_size")
        val KEY_WALLPAPER = stringPreferencesKey("chat_wallpaper")
        val KEY_ENTER_TO_SEND = booleanPreferencesKey("enter_to_send")
        val KEY_NOTIF_ENABLED = booleanPreferencesKey("notif_enabled")
        val KEY_NOTIF_SOUND = booleanPreferencesKey("notif_sound")
        val KEY_NOTIF_VIBRATE = booleanPreferencesKey("notif_vibrate")
        val KEY_NOTIF_PREVIEW = booleanPreferencesKey("notif_preview")
        val KEY_READ_RECEIPTS = booleanPreferencesKey("read_receipts")
        val KEY_LAST_SEEN = stringPreferencesKey("last_seen_vis")
        val KEY_PHOTO_VIS = stringPreferencesKey("photo_vis")
        val KEY_ABOUT_VIS = stringPreferencesKey("about_vis")
        val KEY_AUTO_DOWNLOAD = stringPreferencesKey("media_auto_download")
        val KEY_RECENT_SEARCHES = stringSetPreferencesKey("recent_searches")
    }
}
