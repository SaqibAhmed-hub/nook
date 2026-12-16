package com.nook.chat.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightScheme = lightColorScheme(
    primary = Pine,
    onPrimary = Color.White,
    primaryContainer = PineMist,
    onPrimaryContainer = PineDeep,
    secondary = Color(0xFF4D6360),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E4E0),
    onSecondaryContainer = Color(0xFF0A1F1C),
    tertiary = Color(0xFF8A5A00),
    background = Mineral,
    onBackground = Ink,
    surface = Mineral,
    onSurface = Ink,
    surfaceVariant = Color(0xFFDBE5E1),
    onSurfaceVariant = InkSoft,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F4F2),
    surfaceContainer = MineralRaised,
    surfaceContainerHigh = MineralHigh,
    surfaceContainerHighest = Color(0xFFDCE4E1),
    outline = Color(0xFF6F7976),
    outlineVariant = Color(0xFFBFC9C5),
    error = Color(0xFFB3261E),
)

private val DarkScheme = darkColorScheme(
    primary = NightPine,
    onPrimary = Color(0xFF00382E),
    primaryContainer = NightPineContainer,
    onPrimaryContainer = Color(0xFFB8EEDF),
    secondary = Color(0xFFB3CBC6),
    onSecondary = Color(0xFF1E3532),
    secondaryContainer = Color(0xFF344B48),
    onSecondaryContainer = Color(0xFFCFE7E2),
    tertiary = NightLantern,
    background = NightBase,
    onBackground = NightInk,
    surface = NightBase,
    onSurface = NightInk,
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = NightInkSoft,
    surfaceContainerLowest = Color(0xFF0A0F0E),
    surfaceContainerLow = Color(0xFF151C1A),
    surfaceContainer = NightRaised,
    surfaceContainerHigh = NightHigh,
    surfaceContainerHighest = Color(0xFF2E3735),
    outline = Color(0xFF89938F),
    outlineVariant = Color(0xFF3F4946),
    error = Color(0xFFF2B8B5),
)

/** Colors outside the Material scheme. */
@Immutable
data class NookColors(
    val lantern: Color,
    val userBubble: Color,
    val onUserBubble: Color,
    val codeBackground: Color,
)

val LocalNookColors = staticCompositionLocalOf {
    NookColors(Lantern, Pine, Color.White, MineralHigh)
}

object NookShapes {
    /** User bubbles: rounded everywhere except the corner pointing at the sender. */
    val UserBubble = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
    val Composer = RoundedCornerShape(26.dp)
    val Thumbnail = RoundedCornerShape(14.dp)
    val Code = RoundedCornerShape(10.dp)
}

@Composable
fun NookTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    /** Off by default so the brand palette shows; set true to follow the wallpaper on Android 12+. */
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkScheme
        else -> LightScheme
    }
    val extra = if (darkTheme) {
        NookColors(NightLantern, NightPineContainer, Color(0xFFE6F4EF), NightHigh)
    } else {
        NookColors(Lantern, Pine, Color.White, MineralHigh)
    }
    CompositionLocalProvider(LocalNookColors provides extra) {
        MaterialTheme(colorScheme = scheme, typography = NookTypography, content = content)
    }
}
