package com.feng.suite.feature.recorder.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RecorderStatus {
    IDLE,
    RECORDING,
    PAUSED
}

/**
 * 全局录音运行态单例，供主界面日期指示点与隐藏录音管理页响应式订阅。
 */
object RecorderStateHolder {
    private val _status = MutableStateFlow(RecorderStatus.IDLE)
    val status: StateFlow<RecorderStatus> = _status.asStateFlow()

    private val _elapsedSeconds = MutableStateFlow(0L)
    val elapsedSeconds: StateFlow<Long> = _elapsedSeconds.asStateFlow()

    private val _currentFileName = MutableStateFlow<String?>(null)
    val currentFileName: StateFlow<String?> = _currentFileName.asStateFlow()

    internal fun setRecording(fileName: String) {
        _currentFileName.value = fileName
        _elapsedSeconds.value = 0L
        _status.value = RecorderStatus.RECORDING
    }

    internal fun setPaused() {
        if (_status.value == RecorderStatus.RECORDING) {
            _status.value = RecorderStatus.PAUSED
        }
    }

    internal fun setResumed() {
        if (_status.value == RecorderStatus.PAUSED) {
            _status.value = RecorderStatus.RECORDING
        }
    }

    internal fun incrementElapsedSecond() {
        if (_status.value == RecorderStatus.RECORDING) {
            _elapsedSeconds.value += 1L
        }
    }

    internal fun setIdle() {
        _status.value = RecorderStatus.IDLE
        _elapsedSeconds.value = 0L
        _currentFileName.value = null
    }
}
