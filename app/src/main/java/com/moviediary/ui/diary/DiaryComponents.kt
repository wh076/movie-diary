package com.moviediary.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moviediary.R
import com.moviediary.ui.details.WatchProgress
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.media.MediaPoster
import com.moviediary.ui.media.MediaSummary

internal val diaryCardSpacing = 12.dp

// Переиспользуемые секции
// Панель задаёт оформление, а содержимое получает как Composable-лямбду.
@Composable
internal fun DiarySection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        DiaryPanel(content)
    }
}

@Composable
internal fun DiaryPanel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

// Карточка дневника
// Заголовок и постер общие, а статус, оценку или дату вызывающий экран добавляет через content.
@Composable
internal fun DiaryMediaCard(
    summary: MediaSummary,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MediaPoster(summary.posterUrl, Modifier.size(width = 60.dp, height = 90.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(summary.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(stringResource(summary.key.type.label), summary.year?.toString())
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                content()
            }
        }
    }
}

// Метки и показатели
// Принимаем Modifier у метки статуса, чтобы родитель мог задать её размещение.
@Composable
internal fun StatusLabel(status: WatchStatus, modifier: Modifier = Modifier) {
    val color = when (status) {
        WatchStatus.WATCHING -> Color(0xFF4A9FDB)
        WatchStatus.REWATCHING -> Color(0xFFAA80D9)
        WatchStatus.COMPLETED -> Color(0xFF4BAE80)
        WatchStatus.PLANNED -> MaterialTheme.colorScheme.primary
        WatchStatus.DROPPED -> Color(0xFFD77673)
        WatchStatus.NOT_STARTED -> Color(0xFF8A868F)
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(stringResource(status.label), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun MetricRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun ProgressLabel(progress: WatchProgress) {
    val total = progress.total
    Text(
        if (total == null) stringResource(R.string.watched_count_unknown_total, progress.watched)
        else stringResource(R.string.watched_count, progress.watched, total)
    )
}
