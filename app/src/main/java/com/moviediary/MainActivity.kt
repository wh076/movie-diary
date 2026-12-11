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
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.moviediary.di.MovieDiaryApplication
import com.moviediary.navigation.MovieDiaryNavHost
import com.moviediary.ui.profile.ProfileViewModel
import com.moviediary.ui.profile.ThemeMode
import com.moviediary.ui.theme.MovieDiaryTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Подключает общий репозиторий, тему приложения и граф экранов Compose. */
class MainActivity : ComponentActivity() {
    // Настройки внешнего вида
    // ViewModel уровня Activity передаёт выбранную тему и экрану профиля, и корню приложения.
    private val profileViewModel: ProfileViewModel by viewModels {
        val preferences = getSharedPreferences("appearance", MODE_PRIVATE)
        viewModelFactory {
            initializer {
                fun readTheme(): ThemeMode? {
                    val name = preferences.getString("theme", null)
                    return ThemeMode.entries.firstOrNull { it.name == name }
                }
                ProfileViewModel(
                    createSavedStateHandle(),
                    readTheme() ?: ThemeMode.DARK,
                    readMode = { withContext(Dispatchers.IO) { readTheme() } }
                ) { mode ->
                    preferences.edit().putString("theme", mode.name).apply()
                }
            }
        }
    }

    // Запуск интерфейса
    // Compose читает состояние темы с учётом жизненного цикла Activity.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = (application as MovieDiaryApplication).container.repository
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
                MovieDiaryNavHost(profileState, profileViewModel::onThemeChange, profileViewModel::refresh, repository)
            }
        }
    }
}
