package com.moviediary

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moviediary.navigation.MovieDiaryNavHost
import com.moviediary.ui.profile.ProfileViewModel
import com.moviediary.ui.profile.ThemeMode
import com.moviediary.ui.theme.MovieDiaryTheme

class MainActivity : ComponentActivity() {
    private val profileViewModel: ProfileViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val profileState by profileViewModel.uiState.collectAsStateWithLifecycle()
            val dark = when (profileState.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            SideEffect {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.argb(102, 0, 0, 0))
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            MovieDiaryTheme(dark = dark) {
                MovieDiaryNavHost(profileState, profileViewModel::onThemeChange)
            }
        }
    }
}
