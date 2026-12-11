package com.moviediary.ui.diary

import com.moviediary.ui.media.LoadState
import com.moviediary.ui.media.MediaFailure
import com.moviediary.ui.media.mediaFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class DiaryFeedState(
    val content: LoadState<DiarySnapshot> = LoadState.Unavailable,
    val refreshing: Boolean = false,
    val failure: MediaFailure? = null
)

/** Общая подписка на дневник для главной, коллекции и статистики. Scope передаёт ViewModel. */
internal class DiaryFeed(
    private val repository: DiaryRepository?,
    private val scope: CoroutineScope
) {
    private val mutableState = MutableStateFlow(DiaryFeedState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    init {
        reload()
    }

    // Повторная подписка и обновление
    // Заменяем предыдущую корутину и при наличии готовых данных оставляем их на экране.
    fun reload(refresh: Boolean = false) {
        val source = repository ?: return
        if (state.value.refreshing || state.value.content == LoadState.Loading) return
        val cached = state.value.content as? LoadState.Ready
        job?.cancel()
        mutableState.value = DiaryFeedState(cached ?: LoadState.Loading, refreshing = refresh)
        job = scope.launch {
            try {
                val refreshFailure = if (refresh) {
                    try {
                        source.refreshDiary()
                        null
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        error.mediaFailure()
                    }
                } else null
                ensureActive()
                // Room присылает первый снимок и следующие изменения без ручного запроса от экрана.
                source.observeDiary().collect {
                    ensureActive()
                    mutableState.value = DiaryFeedState(LoadState.Ready(it), failure = refreshFailure)
                }
                ensureActive()
                if (state.value.content == LoadState.Loading || state.value.refreshing) {
                    mutableState.value = DiaryFeedState(cached ?: LoadState.Error, failure = MediaFailure.STORAGE)
                }
            // Отмена при замене подписки или очистке ViewModel не считается ошибкой загрузки.
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                ensureActive()
                val content = state.value.content as? LoadState.Ready ?: LoadState.Error
                mutableState.value = DiaryFeedState(content, failure = error.mediaFailure())
            }
        }
    }
}
