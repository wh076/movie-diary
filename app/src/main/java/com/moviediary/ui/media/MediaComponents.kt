package com.moviediary.ui.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.moviediary.R

// Общий постер
// Размер задаёт вызывающий экран через Modifier. Coil загружает изображение поверх заглушки без дискового кэша.
@Composable
fun MediaPoster(url: String?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.poster_missing),
            modifier = Modifier.padding(4.dp),
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(url)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

// Общая обратная связь при загрузке
// При ошибке показываем её причину и передаём повторную попытку обработчику экрана.
@Composable
fun MediaLoadFeedback(
    state: LoadState<*>,
    unavailableText: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    failure: MediaFailure? = null
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (state) {
            LoadState.Loading -> CircularProgressIndicator()
            LoadState.Unavailable -> Text(
                stringResource(unavailableText),
                modifier = Modifier.padding(24.dp),
                textAlign = TextAlign.Center
            )
            LoadState.Error -> Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(failure?.label ?: R.string.load_failed), textAlign = TextAlign.Center)
                Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) {
                    Text(stringResource(R.string.retry))
                }
            }
            is LoadState.Ready -> Unit
        }
    }
}

@Composable
fun RefreshError(failure: MediaFailure) {
    Text(stringResource(failure.label), color = MaterialTheme.colorScheme.error)
}
