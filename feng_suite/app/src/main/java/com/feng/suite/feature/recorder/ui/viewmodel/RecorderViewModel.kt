package com.feng.suite.feature.recorder.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.feng.suite.feature.recorder.data.RecordingItem
import com.feng.suite.feature.recorder.data.RecordingRepository
import com.feng.suite.feature.recorder.service.RecorderStateHolder
import com.feng.suite.feature.recorder.service.RecorderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlaybackUiState(
    val playingItemId: Long? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Int = 0,
    val durationMs: Int = 0
)

class RecorderViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = RecordingRepository(application.applicationContext)

    val recorderStatus: StateFlow<RecorderStatus> = RecorderStateHolder.status
    val elapsedSeconds: StateFlow<Long> = RecorderStateHolder.elapsedSeconds
    val currentFileName: StateFlow<String?> = RecorderStateHolder.currentFileName

    private val _recordings = MutableStateFlow<List<RecordingItem>>(emptyList())
    val recordings: StateFlow<List<RecordingItem>> = _recordings.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackUiState())
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    init {
        refreshRecordings()
        viewModelScope.launch {
            var previousStatus = RecorderStateHolder.status.value
            RecorderStateHolder.status.collect { currentStatus ->
                if (previousStatus != RecorderStatus.IDLE && currentStatus == RecorderStatus.IDLE) {
                    delay(250L)
                    refreshRecordings()
                }
                previousStatus = currentStatus
            }
        }
    }

    fun refreshRecordings() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                repository.loadRecordings()
            }
            _recordings.value = list
        }
    }

    fun togglePlayback(item: RecordingItem) {
        val current = _playbackState.value
        if (current.playingItemId == item.id && mediaPlayer != null) {
            if (current.isPlaying) {
                pausePlayback()
            } else {
                resumePlayback()
            }
            return
        }
        startPlayback(item)
    }

    private fun startPlayback(item: RecordingItem) {
        stopPlayback()
        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(getApplication(), item.uri)
                prepare()
                setOnCompletionListener {
                    stopPlayback()
                }
                start()
            }
            mediaPlayer = player
            val duration = player.duration.coerceAtLeast(item.durationMs.toInt())
            _playbackState.value = PlaybackUiState(
                playingItemId = item.id,
                isPlaying = true,
                currentPositionMs = 0,
                durationMs = duration
            )
            startProgressPolling()
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    private fun pausePlayback() {
        try {
            mediaPlayer?.pause()
            progressJob?.cancel()
            _playbackState.value = _playbackState.value.copy(isPlaying = false)
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    private fun resumePlayback() {
        try {
            mediaPlayer?.start()
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            startProgressPolling()
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    fun seekTo(positionMs: Int) {
        val player = mediaPlayer ?: return
        try {
            val clamped = positionMs.coerceIn(0, _playbackState.value.durationMs.coerceAtLeast(0))
            player.seekTo(clamped)
            _playbackState.value = _playbackState.value.copy(currentPositionMs = clamped)
        } catch (_: Exception) {
        }
    }

    fun stopPlayback() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        _playbackState.value = PlaybackUiState()
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isActive) {
                val player = mediaPlayer ?: break
                val pos = try {
                    player.currentPosition
                } catch (_: Exception) {
                    break
                }
                _playbackState.value = _playbackState.value.copy(currentPositionMs = pos)
                delay(200L)
            }
        }
    }

    fun renameRecording(item: RecordingItem, newName: String) {
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                repository.renameRecording(item, newName)
            }
            if (success) {
                refreshRecordings()
            }
        }
    }

    fun deleteRecording(item: RecordingItem) {
        if (_playbackState.value.playingItemId == item.id) {
            stopPlayback()
        }
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                repository.deleteRecording(item)
            }
            if (success) {
                refreshRecordings()
            }
        }
    }

    fun buildShareIntent(item: RecordingItem): Intent {
        return repository.buildShareIntent(item)
    }

    override fun onCleared() {
        stopPlayback()
        super.onCleared()
    }
}
