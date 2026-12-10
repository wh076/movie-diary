package com.moviediary.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Палитры приложения
// Компоненты получают цвета из общей темы MaterialTheme.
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

private val MovieDiaryLightColors = lightColorScheme(
    primary = Color(0xFF735619),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFF3DFB3),
    onSecondaryContainer = Color(0xFF402D0D),
    background = Color(0xFFFFFBF5),
    onBackground = Color(0xFF231C15),
    surface = Color(0xFFFFFBF5),
    onSurface = Color(0xFF231C15),
    onSurfaceVariant = Color(0xFF51463C),
    surfaceContainer = Color(0xFFF2EBE0)
)

/** Применяет выбранную палитру ко всему переданному содержимому Compose. */
@Composable
fun MovieDiaryTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) MovieDiaryColors else MovieDiaryLightColors,
        content = content
    )
}
