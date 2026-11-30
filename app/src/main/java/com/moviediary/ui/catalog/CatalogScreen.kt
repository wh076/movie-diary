package com.moviediary.ui.catalog

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.moviediary.R
import com.moviediary.ui.EmptyScreen

@Composable
fun CatalogScreen() {
    EmptyScreen(message = stringResource(R.string.catalog_empty))
}
