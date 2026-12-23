package dev.mono.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import dev.mono.data.Accent
import dev.mono.data.DarkBackground
import dev.mono.data.Settings
import dev.mono.data.ThemeMode

private val LAVENDER_DARK = Color(0xFFC4BBFF)
private val LAVENDER_LIGHT = Color(0xFF514194)

@Composable
fun isDark(settings: Settings) =
    when (settings.theme) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }

@Composable
fun MonoTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = isDark(settings)
    val context = LocalContext.current
    val primary = accent(context, settings.accent, dark)
    // Notices are drawn on the opposite background, so their action needs the opposite accent.
    val inverse = accent(context, settings.accent, !dark)
    val black = settings.darkBackground == DarkBackground.Black
    MaterialTheme(
        colorScheme =
            remember(dark, black, primary, inverse) { scheme(dark, black, primary, inverse) },
        content = content,
    )
}

private fun accent(context: Context, accent: Accent, dark: Boolean): Color =
    when {
        accent == Accent.Mono -> if (dark) Color.White else Color.Black
        accent == Accent.System && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context).primary
            else dynamicLightColorScheme(context).primary
        else -> if (dark) LAVENDER_DARK else LAVENDER_LIGHT
    }

/**
 * Every surface role is derived from the background and the text color, so menus, dialogs and
 * sliders follow the black and monochrome choices instead of keeping stock purple tints.
 */
private fun scheme(dark: Boolean, black: Boolean, primary: Color, inverse: Color): ColorScheme {
    val background =
        when {
            !dark -> Color(0xFFF9F8FC)
            black -> Color.Black
            else -> Color(0xFF101012)
        }
    val text = if (dark) Color(0xFFE6E1E9) else Color(0xFF1C1B1F)

    fun lift(amount: Float) = lerp(background, text, amount)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = if (dark) Color.Black else Color.White,
        primaryContainer = lerp(background, primary, .32f),
        onPrimaryContainer = text,
        secondary = primary,
        onSecondary = if (dark) Color.Black else Color.White,
        secondaryContainer = lerp(background, primary, .24f),
        onSecondaryContainer = text,
        background = background,
        onBackground = text,
        surface = background,
        onSurface = text,
        surfaceVariant = lift(.10f),
        onSurfaceVariant = lerp(background, text, .74f),
        surfaceTint = primary,
        inverseSurface = text,
        inverseOnSurface = background,
        inversePrimary = inverse,
        surfaceContainerLowest = background,
        surfaceContainerLow = lift(.03f),
        surfaceContainer = lift(.06f),
        surfaceContainerHigh = lift(.09f),
        surfaceContainerHighest = lift(.12f),
        outline = lerp(background, text, .5f),
        outlineVariant = lift(.16f),
    )
}
