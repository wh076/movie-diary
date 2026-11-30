package com.moviediary.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.moviediary.R
import com.moviediary.ui.catalog.CatalogScreen
import com.moviediary.ui.collection.CollectionScreen
import kotlinx.serialization.Serializable

@Serializable
private data object Catalog

@Serializable
private data object Collection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovieDiaryNavHost() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val collectionSelected = backStackEntry?.destination?.hasRoute<Collection>() == true

    Scaffold(
        topBar = {
            val title = if (collectionSelected) R.string.collection else R.string.catalog
            TopAppBar(title = { Text(stringResource(title)) })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = !collectionSelected,
                    onClick = {
                        navController.navigate(Catalog) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = { Icon(painterResource(R.drawable.ic_catalog), contentDescription = null) },
                    label = { Text(stringResource(R.string.catalog)) }
                )
                NavigationBarItem(
                    selected = collectionSelected,
                    onClick = {
                        navController.navigate(Collection) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = { Icon(painterResource(R.drawable.ic_collection), contentDescription = null) },
                    label = { Text(stringResource(R.string.collection)) }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Catalog,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable<Catalog> { CatalogScreen() }
            composable<Collection> { CollectionScreen() }
        }
    }
}
