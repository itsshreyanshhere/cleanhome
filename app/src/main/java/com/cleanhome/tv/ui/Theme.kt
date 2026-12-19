package com.cleanhome.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object Palette {
    val background = Color(0xFF0E0F11)
    val surface = Color(0xFF1F2023)
    val surfaceHigh = Color(0xFF2A2B2F)
    val pill = Color(0xB3202124)
    val pillFocused = Color(0xFFE8EAED)
    val onPillFocused = Color(0xFF202124)
    val text = Color(0xFFE8EAED)
    val textDim = Color(0xFF9AA0A6)
    val accent = Color(0xFF8AB4F8)
    val good = Color(0xFF81C995)
    val bad = Color(0xFFF28B82)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CleanHomeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.accent,
            background = Palette.background,
            surface = Palette.surface,
            onSurface = Palette.text,
            onBackground = Palette.text,
        ),
        content = content,
    )
}
