package com.moviediary.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.moviediary.R
import com.moviediary.ui.media.RefreshError
import com.moviediary.ui.diary.DiarySection

// Профиль и выбор темы
// Экран показывает тему из состояния Activity, а изменение передаёт через обработчик.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(state: ProfileUiState, onThemeChange: (ThemeMode) -> Unit, onRefresh: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            state.failure?.let { RefreshError(it) }
            DiarySection(stringResource(R.string.profile_appearance)) {
                Column(Modifier.selectableGroup()) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = state.themeMode == mode
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = selected,
                                enabled = !state.refreshing,
                                onClick = { onThemeChange(mode) },
                                role = Role.RadioButton
                            ).padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(stringResource(mode.label))
                        }
                    }
                }
            }
            // Сведения о приложении и источник данных
            DiarySection(stringResource(R.string.app_name)) {
                Text(stringResource(R.string.profile_about))
                Text(stringResource(R.string.profile_storage))
            }
            DiarySection(stringResource(R.string.profile_tmdb_title)) {
                Image(
                    painter = painterResource(R.drawable.tmdb_logo),
                    contentDescription = stringResource(R.string.profile_tmdb_title),
                    modifier = Modifier.width(56.dp)
                        .clickable(role = Role.Button) { uriHandler.openUri("https://www.themoviedb.org") }
                )
                Text(stringResource(R.string.profile_tmdb_attribution))
                Text(stringResource(R.string.profile_tmdb_disclaimer))
            }
        }
    }
}
