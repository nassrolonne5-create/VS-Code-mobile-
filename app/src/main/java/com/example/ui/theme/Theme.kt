package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.model.IdeThemePalette
import com.example.data.model.IdeThemes

val LocalIdeTheme = staticCompositionLocalOf { IdeThemes.ObsidianDark }

@Composable
fun CodePulseTheme(
    idePalette: IdeThemePalette = IdeThemes.ObsidianDark,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = idePalette.primaryAccent,
        secondary = idePalette.secondaryAccent,
        tertiary = CodePulseEmerald,
        background = idePalette.editorBg,
        surface = idePalette.sidebarBg,
        surfaceVariant = idePalette.activeLineBg,
        onPrimary = idePalette.activityBarBg,
        onSecondary = idePalette.textPrimary,
        onBackground = idePalette.textPrimary,
        onSurface = idePalette.textPrimary,
        onSurfaceVariant = idePalette.textSecondary,
        outline = idePalette.borderColor
    )

    CompositionLocalProvider(LocalIdeTheme provides idePalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    CodePulseTheme(content = content)
}
