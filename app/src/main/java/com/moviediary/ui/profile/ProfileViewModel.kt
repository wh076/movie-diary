package com.moviediary.ui.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.R
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class ThemeMode(val label: Int) {
    DARK(R.string.theme_dark), LIGHT(R.string.theme_light), SYSTEM(R.string.theme_system)
}

data class ProfileUiState(val themeMode: ThemeMode = ThemeMode.DARK)

class ProfileViewModel(
    private val savedState: SavedStateHandle,
    initialMode: ThemeMode = ThemeMode.DARK,
    private val persistMode: (ThemeMode) -> Unit = {}
) : ViewModel() {
    private val mode = savedState.getStateFlow("theme_mode", initialMode.name)
    val uiState = mode.map { ProfileUiState(ThemeMode.valueOf(it)) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ProfileUiState(ThemeMode.valueOf(mode.value)))

    fun onThemeChange(value: ThemeMode) {
        savedState["theme_mode"] = value.name
        persistMode(value)
    }
}
