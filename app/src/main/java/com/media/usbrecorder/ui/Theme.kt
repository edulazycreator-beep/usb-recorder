package com.media.usbrecorder.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0B0F13)
val Panel = Color(0xFF171D22)
val Mint = Color(0xFFB5F27B)
val Muted = Color(0xFF8D9A9E)
val Danger = Color(0xFFED817A)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mint,
            onPrimary = Ink,
            background = Ink,
            onBackground = Color(0xFFEDF5EC),
            surface = Panel,
            onSurface = Color(0xFFEDF5EC),
            surfaceVariant = Color(0xFF242D31),
            onSurfaceVariant = Muted,
            error = Danger
        ),
        content = content
    )
}
