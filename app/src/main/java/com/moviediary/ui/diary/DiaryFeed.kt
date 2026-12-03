package com.moviediary.ui.diary

import com.moviediary.ui.media.LoadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class DiaryFeed(
    private val repository: DiaryRepository?,
    private val scope: CoroutineScope
) {
    private val mutableState = MutableStateFlow<LoadState<DiarySnapshot>>(LoadState.Unavailable)
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    init {
        reload()
    }

    fun reload(refresh: Boolean = false) {
        val source = repository ?: return
        job?.cancel()
        mutableState.value = LoadState.Loading
        job = scope.launch {
            try {
                if (refresh) source.refreshDiary()
                ensureActive()
                source.observeDiary().collect {
                    ensureActive()
                    mutableState.value = LoadState.Ready(it)
                }
                ensureActive()
                if (state.value == LoadState.Loading) mutableState.value = LoadState.Error
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                ensureActive()
                mutableState.value = LoadState.Error
            }
        }
    }
}
