package com.moviediary.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.moviediary.R
import com.moviediary.ui.EmptyScreen
import com.moviediary.ui.catalog.CatalogScreen
import com.moviediary.ui.catalog.CatalogViewModel
import com.moviediary.ui.collection.CollectionScreen
import com.moviediary.ui.collection.CollectionViewModel
import com.moviediary.ui.details.DetailsScreen
import com.moviediary.ui.details.DetailsViewModel
import com.moviediary.ui.diary.DiaryRepository
import com.moviediary.ui.home.HomeScreen
import com.moviediary.ui.home.HomeViewModel
import com.moviediary.ui.media.MediaKey
import com.moviediary.ui.media.MediaType
import com.moviediary.ui.profile.ProfileScreen
import com.moviediary.ui.profile.ProfileUiState
import com.moviediary.ui.profile.ThemeMode
import com.moviediary.ui.stats.StatsScreen
import com.moviediary.ui.stats.StatsViewModel
import kotlinx.serialization.Serializable

// Типизированные маршруты
// Вкладки не требуют аргументов, а карточке достаточно идентификатора и типа произведения.
@Serializable
private data object Home

@Serializable
private data object Catalog

@Serializable
private data object Collection

@Serializable
private data object Stats

@Serializable
private data object Profile

@Serializable
private data class Details(val id: String, val type: String)

private enum class Tab(val route: Any, val label: Int, val title: Int, val icon: Int) {
    HOME(Home, R.string.home_tab, R.string.app_name, R.drawable.ic_home),
    CATALOG(Catalog, R.string.catalog, R.string.catalog, R.drawable.ic_catalog),
    COLLECTION(Collection, R.string.collection, R.string.collection, R.drawable.ic_collection),
    STATS(Stats, R.string.stats_title, R.string.stats_title, R.drawable.ic_stats),
    PROFILE(Profile, R.string.profile_title, R.string.profile_title, R.drawable.ic_profile)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovieDiaryNavHost(
    profileState: ProfileUiState,
    onThemeChange: (ThemeMode) -> Unit,
    onProfileRefresh: () -> Unit,
    repository: DiaryRepository
) {
    // Текущий экран и переход к карточке
    // Состояние стека определяет заголовок и видимость нижней панели.
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val detailsSelected = destination?.hasRoute<Details>() == true
    val selectedTab = Tab.entries.firstOrNull { destination?.hasRoute(it.route::class) == true }
        ?: Tab.HOME
    val onMediaClick: (MediaKey) -> Unit = { key ->
        if (navController.currentDestination?.hasRoute<Details>() != true) {
            navController.navigate(Details(key.id, key.type.routeValue))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (detailsSelected) R.string.details_title else selectedTab.title)) },
                navigationIcon = {
                    if (detailsSelected) {
                        TextButton(onClick = { navController.popBackStack() }) {
                            Text(stringResource(R.string.back))
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (!detailsSelected) NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = {
                            // При смене вкладки сохраняем её состояние и восстанавливаем его при возврате.
                            if (selectedTab != tab) navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(stringResource(tab.label)) }
                    )
                }
            }
        }
    ) { innerPadding ->
        // Связывание экранов с ViewModel
        // Фабрики получают общий Repository, а экраны принимают состояние и обработчики действий.
        NavHost(navController, startDestination = Home, modifier = Modifier.padding(innerPadding)) {
            composable<Home> {
                val model: HomeViewModel = viewModel(factory = viewModelFactory {
                    initializer { HomeViewModel(repository) }
                })
                val state by model.uiState.collectAsStateWithLifecycle()
                // При возвращении на главную заново берём текущую дату для сводки.
                LifecycleResumeEffect(model) {
                    model.onResume()
                    onPauseOrDispose {}
                }
                HomeScreen(state, model::refresh, model::retry, onMediaClick)
            }
            composable<Catalog> {
                val model: CatalogViewModel = viewModel(factory = viewModelFactory {
                    initializer { CatalogViewModel(createSavedStateHandle(), repository) }
                })
                val state by model.uiState.collectAsStateWithLifecycle()
                CatalogScreen(
                    state = state,
                    onQueryChange = model::onQueryChange,
                    onCategoryChange = model::onCategoryChange,
                    onRetry = model::retry,
                    onMediaClick = onMediaClick
                )
            }
            composable<Collection> {
                val model: CollectionViewModel = viewModel(factory = viewModelFactory {
                    initializer { CollectionViewModel(createSavedStateHandle(), repository) }
                })
                val state by model.uiState.collectAsStateWithLifecycle()
                CollectionScreen(
                    state = state,
                    onQuery = model::onQuery,
                    onStatus = model::onStatus,
                    onType = model::onType,
                    onSort = model::onSort,
                    onYear = model::onYear,
                    onGenre = model::onGenre,
                    onResetExtras = model::resetExtraFilters,
                    onRefresh = model::refresh,
                    onRetry = model::retry,
                    onMediaClick = onMediaClick
                )
            }
            composable<Stats> {
                val model: StatsViewModel = viewModel(factory = viewModelFactory {
                    initializer { StatsViewModel(repository) }
                })
                val state by model.uiState.collectAsStateWithLifecycle()
                StatsScreen(state, model::refresh, model::retry, onMediaClick)
            }
            composable<Profile> {
                ProfileScreen(profileState, onThemeChange, onProfileRefresh)
            }
            // Восстановление аргументов карточки
            // Проверяем тип и ID до создания ViewModel, привязанной к записи графа.
            composable<Details> { entry ->
                val route = entry.toRoute<Details>()
                val type = MediaType.entries.firstOrNull { it.routeValue == route.type }
                if (type == null || route.id.isBlank()) {
                    EmptyScreen(stringResource(R.string.details_invalid))
                } else {
                    val model: DetailsViewModel = viewModel(factory = viewModelFactory {
                        initializer { DetailsViewModel(MediaKey(route.id, type), repository) }
                    })
                    val state by model.uiState.collectAsStateWithLifecycle()
                    DetailsScreen(
                        state, model::retry, model::onRatingChange, model::onStatusChange,
                        model::onAddToCollection, model::onSeasonProgress, model::onConfirmWatch, model::onRemove,
                        model::onEpisodesRequested, model::onEpisodesClosed
                    )
                }
            }
        }
    }
}
