package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.preferences.ChatWallpaper
import com.example.data.preferences.FontSizeOption
import com.example.data.preferences.ThemeMode

@Immutable
data class HeyDudeColors(
    val incomingBubble: Color,
    val outgoingBubble: Color,
    val outgoingText: Color,
    val headerBg: Color,
    val headerContent: Color,
    val divider: Color,
    val success: Color,
    val error: Color,
    val readTick: Color,
    val statusRingUnseen: Color,
    val statusRingSeen: Color,
    val chatCanvas: Color,
    val isDark: Boolean
)

val LocalHeyDudeColors = staticCompositionLocalOf {
    HeyDudeColors(
        incomingBubble = Color.White,
        outgoingBubble = OutgoingBubbleLight,
        outgoingText = BrandTextPrimary,
        headerBg = BrandBlue,
        headerContent = Color.White,
        divider = BrandDivider,
        success = BrandSuccess,
        error = BrandError,
        readTick = BrandBlue,
        statusRingUnseen = BrandBlue,
        statusRingSeen = Color(0xFFB8C4D4),
        chatCanvas = BrandBackground,
        isDark = false
    )
}

@Composable
fun HeyDudeTheme(
    themeMode: ThemeMode = ThemeMode.BLUE,
    fontSize: FontSizeOption = FontSizeOption.MEDIUM,
    wallpaper: ChatWallpaper = ChatWallpaper.DEFAULT,
    content: @Composable () -> Unit
) {
    val effectiveDark = themeMode == ThemeMode.DARK

    val colorScheme = when (themeMode) {
        ThemeMode.DARK -> darkColorScheme(
            primary = BrandBlueLight,
            onPrimary = Color.White,
            primaryContainer = Color(0xFF1D345C),
            onPrimaryContainer = Color(0xFFD6E6FF),
            secondary = BrandSuccess,
            onSecondary = Color.White,
            background = DarkBg,
            onBackground = DarkTextPrimary,
            surface = DarkSurface,
            onSurface = DarkTextPrimary,
            surfaceVariant = DarkSurfaceElevated,
            onSurfaceVariant = DarkTextSecondary,
            outline = DarkDivider,
            error = BrandError
        )
        ThemeMode.LIGHT -> lightColorScheme(
            primary = BrandBlue,
            onPrimary = Color.White,
            primaryContainer = BrandBlueSoft,
            onPrimaryContainer = BrandBlueDark,
            secondary = BrandSuccess,
            onSecondary = Color.White,
            background = Color.White,
            onBackground = BrandTextPrimary,
            surface = Color.White,
            onSurface = BrandTextPrimary,
            surfaceVariant = Color(0xFFF3F6FB),
            onSurfaceVariant = BrandTextSecondary,
            outline = BrandDivider,
            error = BrandError
        )
        ThemeMode.BLUE -> lightColorScheme(
            primary = BrandBlue,
            onPrimary = Color.White,
            primaryContainer = BrandBlueSoft,
            onPrimaryContainer = BrandBlueDark,
            secondary = BrandSuccess,
            onSecondary = Color.White,
            background = BrandBackground,
            onBackground = BrandTextPrimary,
            surface = BrandSurface,
            onSurface = BrandTextPrimary,
            surfaceVariant = Color(0xFFECF2FD),
            onSurfaceVariant = BrandTextSecondary,
            outline = BrandDivider,
            error = BrandError
        )
        ThemeMode.PURPLE -> lightColorScheme(
            primary = AccentPurple,
            onPrimary = Color.White,
            primaryContainer = AccentPurpleSoft,
            onPrimaryContainer = Color(0xFF4C1D95),
            secondary = BrandSuccess,
            onSecondary = Color.White,
            background = Color(0xFFF9F6FF),
            onBackground = BrandTextPrimary,
            surface = Color.White,
            onSurface = BrandTextPrimary,
            surfaceVariant = Color(0xFFF1EBFB),
            onSurfaceVariant = BrandTextSecondary,
            outline = Color(0xFFE6DCF5),
            error = BrandError
        )
        ThemeMode.GREEN -> lightColorScheme(
            primary = AccentGreen,
            onPrimary = Color.White,
            primaryContainer = AccentGreenSoft,
            onPrimaryContainer = Color(0xFF0A6646),
            secondary = BrandBlue,
            onSecondary = Color.White,
            background = Color(0xFFF3FBF8),
            onBackground = BrandTextPrimary,
            surface = Color.White,
            onSurface = BrandTextPrimary,
            surfaceVariant = Color(0xFFE8F5EF),
            onSurfaceVariant = BrandTextSecondary,
            outline = Color(0xFFD3ECE0),
            error = BrandError
        )
    }

    val canvasColor = if (effectiveDark) {
        DarkBg
    } else {
        when (wallpaper) {
            ChatWallpaper.CLASSIC -> Color.White
            ChatWallpaper.OCEAN -> Color(0xFFE9F3FF)
            ChatWallpaper.MINT -> Color(0xFFEAF7F1)
            ChatWallpaper.SLATE -> Color(0xFFEDF1F7)
            ChatWallpaper.DEFAULT -> colorScheme.background
        }
    }

    val extraColors = HeyDudeColors(
        incomingBubble = if (effectiveDark) IncomingBubbleDark else Color.White,
        outgoingBubble = when (themeMode) {
            ThemeMode.DARK -> OutgoingBubbleDark
            ThemeMode.PURPLE -> OutgoingBubblePurple
            ThemeMode.GREEN -> OutgoingBubbleGreen
            else -> OutgoingBubbleLight
        },
        outgoingText = if (effectiveDark) Color.White else BrandTextPrimary,
        headerBg = if (effectiveDark) DarkSurface else if (themeMode == ThemeMode.LIGHT) Color.White else colorScheme.primary,
        headerContent = if (effectiveDark) Color.White else if (themeMode == ThemeMode.LIGHT) BrandTextPrimary else Color.White,
        divider = if (effectiveDark) DarkDivider else colorScheme.outline,
        success = BrandSuccess,
        error = BrandError,
        readTick = if (effectiveDark) BrandBlueLight else colorScheme.primary,
        statusRingUnseen = colorScheme.primary,
        statusRingSeen = if (effectiveDark) Color(0xFF475569) else Color(0xFFCBD5E1),
        chatCanvas = canvasColor,
        isDark = effectiveDark
    )

    CompositionLocalProvider(LocalHeyDudeColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildHeyDudeTypography(fontSize.scale),
            content = content
        )
    }
}

@Suppress("unused")
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    HeyDudeTheme(themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.BLUE, content = content)
}
