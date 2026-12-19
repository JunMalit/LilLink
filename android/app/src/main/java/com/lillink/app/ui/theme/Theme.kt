package com.lillink.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LilLinkColorScheme = lightColorScheme(
    primary = LilLinkOrchid,
    onPrimary = LilLinkInk,
    primaryContainer = LilLinkBlush,
    onPrimaryContainer = LilLinkInk,
    secondary = LilLinkAqua,
    onSecondary = LilLinkInk,
    secondaryContainer = LilLinkAqua,
    onSecondaryContainer = LilLinkInk,
    tertiary = LilLinkPeach,
    onTertiary = LilLinkInk,
    tertiaryContainer = LilLinkPeach,
    onTertiaryContainer = LilLinkInk,
    background = LilLinkBackground,
    onBackground = LilLinkInk,
    surface = LilLinkCardSurface,
    onSurface = LilLinkInk,
    surfaceVariant = LilLinkPadSurface,
    onSurfaceVariant = LilLinkInkMuted,
    outline = LilLinkOutline,
    outlineVariant = LilLinkBlush,
    error = LilLinkError,
    onError = LilLinkOnError,
    errorContainer = LilLinkErrorContainer,
    onErrorContainer = LilLinkInk,
)

/**
 * The Lil Link look. Light pastel only for v1; a dark scheme can be added later by choosing a
 * second color scheme here. Dynamic (wallpaper) color is deliberately not used, so the palette
 * is the same on every phone.
 */
@Composable
fun LilLinkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LilLinkColorScheme,
        typography = LilLinkTypography,
        shapes = LilLinkShapes,
        content = content,
    )
}