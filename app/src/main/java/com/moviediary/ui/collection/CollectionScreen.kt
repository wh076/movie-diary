package com.moviediary.ui.collection

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.moviediary.R
import com.moviediary.ui.EmptyScreen

@Composable
fun CollectionScreen() {
    EmptyScreen(message = stringResource(R.string.collection_empty))
}
