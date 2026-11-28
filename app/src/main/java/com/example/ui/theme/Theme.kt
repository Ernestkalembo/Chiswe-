package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.compose.foundation.shape.RoundedCornerShape

private val ChisweLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = DangerRed
)

private val ChisweDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = DangerRed
)

@Immutable
data class ChisweChatColors(
    val chatCanvas: Color,
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val onlineIndicator: Color,
    val seenTick: Color,
    val unreadBadge: Color,
    val mutedBadge: Color,
    val isDark: Boolean
)

val LocalChisweChatColors = staticCompositionLocalOf {
    ChisweChatColors(
        chatCanvas = ChatCanvasLight,
        outgoingBubble = OutgoingBubbleLight,
        incomingBubble = IncomingBubbleLight,
        onlineIndicator = OnlineGreen,
        seenTick = SeenBlue,
        unreadBadge = UnreadBadgeColor,
        mutedBadge = MutedBadgeColor,
        isDark = false
    )
}

val ChisweShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun ChisweTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ChisweDarkColorScheme else ChisweLightColorScheme
    val chatColors = if (darkTheme) {
        ChisweChatColors(
            chatCanvas = ChatCanvasDark,
            outgoingBubble = OutgoingBubbleDark,
            incomingBubble = IncomingBubbleDark,
            onlineIndicator = OnlineGreen,
            seenTick = SeenBlue,
            unreadBadge = DarkPrimary,
            mutedBadge = MutedBadgeColor,
            isDark = true
        )
    } else {
        ChisweChatColors(
            chatCanvas = ChatCanvasLight,
            outgoingBubble = OutgoingBubbleLight,
            incomingBubble = IncomingBubbleLight,
            onlineIndicator = OnlineGreen,
            seenTick = SeenBlue,
            unreadBadge = UnreadBadgeColor,
            mutedBadge = MutedBadgeColor,
            isDark = false
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalChisweChatColors provides chatColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ChisweShapes,
            content = content
        )
    }
}
