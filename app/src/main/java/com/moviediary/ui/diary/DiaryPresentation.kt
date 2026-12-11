package com.moviediary.ui.diary

import com.moviediary.ui.details.WatchProgress
import com.moviediary.ui.details.WatchStatus
import com.moviediary.ui.media.MediaType

data class DiaryCard(
    val entry: DiaryEntry,
    val progress: WatchProgress? = null
)

// Общая модель карточки дневника для списков и статистики. У фильма нет прогресса по сериям.
internal fun DiarySnapshot.card(entry: DiaryEntry): DiaryCard {
    val progress = if (entry.title.summary.key.type == MediaType.TV) {
        seasons[entry.title.summary.key]?.let { seasons ->
            WatchProgress(seasons.watchedEpisodes(), entry.title.episodeCount)
        }
    } else null
    return DiaryCard(entry, progress)
}

internal fun List<DiarySeason>.watchedEpisodes(): Int =
    filter { it.number > 0 }.sumOf { it.watchedCount }

internal fun WatchStatus.inProgress(): Boolean =
    this == WatchStatus.WATCHING || this == WatchStatus.REWATCHING
