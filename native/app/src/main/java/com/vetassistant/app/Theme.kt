package com.vetassistant.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF0B1020)
val Card = Color(0xFF151C33)
val Accent = Color(0xFF2DD4BF)
val Accent2 = Color(0xFF6366F1)
val Warm = Color(0xFFF59E0B)
val Rose = Color(0xFFF43F5E)
val Muted = Color(0xFF94A3B8)

@Composable
fun VetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color(0xFF042F2E),
            background = Bg,
            surface = Card,
            onSurface = Color(0xFFE2E8F0),
            onBackground = Color(0xFFE2E8F0),
            surfaceVariant = Color(0xFF1E2745),
            error = Rose,
        ),
        content = content,
    )
}
