package com.miizix.bullshitblocker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B6B4F),
    onPrimary = Color.White,
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF14171C),
    surface = Color(0xFFF4F5F7),
    onSurface = Color(0xFF14171C),
    onSurfaceVariant = Color(0xFF565D69),
    surfaceContainerHighest = Color(0xFFDFE2E7),
    outline = Color(0xFF7A818D),
    outlineVariant = Color(0xFFDDE0E6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4CC79B),
    onPrimary = Color(0xFF00382A),
    background = Color(0xFF101216),
    onBackground = Color(0xFFE8EAEE),
    surface = Color(0xFF101216),
    onSurface = Color(0xFFE8EAEE),
    onSurfaceVariant = Color(0xFFA2A9B5),
    surfaceContainerHighest = Color(0xFF2B2F37),
    outline = Color(0xFF7A818D),
    outlineVariant = Color(0xFF2B2F37),
)

/** Backgrounds of the status banner. White text is readable on all of them, in both themes. */
object StatusColors {
    val Protected = Color(0xFF0B6B4F)
    val Unprotected = Color(0xFFC8102E)
    val NothingBlocked = Color(0xFF454C58)
}

@Composable
fun BlockerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
