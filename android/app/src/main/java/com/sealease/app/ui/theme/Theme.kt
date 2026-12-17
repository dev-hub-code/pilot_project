package com.sealease.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The web app's palette (frontend/src/app/globals.css).
private val Brand = Color(0xFF1F62C9)
private val BrandText = Color(0xFF1A55AD)
private val BrandOnInk = Color(0xFF8FC0FA)
private val Ink = Color(0xFF0F1F38)
private val Muted = Color(0xFF51607A)
private val Canvas = Color(0xFFF4F7FC)
private val Line = Color(0xFFD8E1EE)

internal val Light = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EDFB),
    onPrimaryContainer = BrandText,
    secondary = BrandText,
    // Selected tabs and segments, the bottom bar, and dialogs: Material's own defaults are lavender.
    secondaryContainer = Color(0xFFE3EDFB),
    onSecondaryContainer = BrandText,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFEDF2F9),
    background = Canvas,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEDF2F9),
    onSurfaceVariant = Muted,
    outline = Line,
    outlineVariant = Line,
    error = Color(0xFFB42318),
)

private val Dark = darkColorScheme(
    primary = BrandOnInk,
    onPrimary = Ink,
    primaryContainer = Color(0xFF173A6E),
    onPrimaryContainer = Color(0xFFD6E6FD),
    secondary = BrandOnInk,
    secondaryContainer = Color(0xFF173A6E),
    onSecondaryContainer = Color(0xFFD6E6FD),
    surfaceContainer = Ink,
    surfaceContainerHigh = Color(0xFF1A2B47),
    surfaceContainerHighest = Color(0xFF1A2B47),
    background = Color(0xFF0B1628),
    onBackground = Color(0xFFE6ECF5),
    surface = Ink,
    onSurface = Color(0xFFE6ECF5),
    surfaceVariant = Color(0xFF1A2B47),
    onSurfaceVariant = Color(0xFFA9B6CB),
    outline = Color(0xFF2C3E5C),
)

@Composable
fun SeaLeaseTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
