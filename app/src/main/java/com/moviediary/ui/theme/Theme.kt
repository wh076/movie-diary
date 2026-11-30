package com.moviediary.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MovieDiaryColors = darkColorScheme(
    primary = Color(0xFFD6B56D),
    onPrimary = Color(0xFF352600),
    secondaryContainer = Color(0xFF483820),
    onSecondaryContainer = Color(0xFFF5D991),
    background = Color(0xFF151416),
    onBackground = Color(0xFFF2ECE7),
    surface = Color(0xFF151416),
    onSurface = Color(0xFFF2ECE7),
    onSurfaceVariant = Color(0xFFCEC5BC),
    surfaceContainer = Color(0xFF231F21)
)

@Composable
fun MovieDiaryTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MovieDiaryColors, content = content)
}
