package com.moviediary.ui.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moviediary.R
import com.moviediary.ui.media.MediaFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ThemeMode(val label: Int) {
    DARK(R.string.theme_dark), LIGHT(R.string.theme_light), SYSTEM(R.string.theme_system)
}

data class ProfileUiState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val refreshing: Boolean = false,
    val failure: MediaFailure? = null
)

/** Управляет темой и получает функции чтения и записи настроек от Activity. */
class ProfileViewModel(
    private val savedState: SavedStateHandle,
    initialMode: ThemeMode = ThemeMode.DARK,
    private val readMode: suspend () -> ThemeMode? = { null },
    private val persistMode: (ThemeMode) -> Unit = {}
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        ProfileUiState(savedState.get<String>("theme_mode")?.let(ThemeMode::valueOf) ?: initialMode)
    )
    val uiState = mutableState.asStateFlow()

    // Сохраняем тему для восстановления Activity и передаём её в постоянное хранилище.
    fun onThemeChange(value: ThemeMode) {
        if (uiState.value.refreshing) return
        savedState["theme_mode"] = value.name
        mutableState.update { it.copy(themeMode = value) }
        persistMode(value)
    }

    // Перечитывание настроек
    // Работа идёт в корутине ViewModel, а ошибка чтения отображается как ошибка хранилища.
    fun refresh() {
        if (uiState.value.refreshing) return
        mutableState.update { it.copy(refreshing = true, failure = null) }
        viewModelScope.launch {
            try {
                readMode()?.let { value ->
                    savedState["theme_mode"] = value.name
                    mutableState.update { it.copy(themeMode = value) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(failure = MediaFailure.STORAGE) }
            } finally {
                mutableState.update { it.copy(refreshing = false) }
            }
        }
    }
}
