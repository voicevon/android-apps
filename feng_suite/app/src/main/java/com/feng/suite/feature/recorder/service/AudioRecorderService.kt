package com.feng.suite.feature.recorder.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 隐藏后台录音前台服务：
 * - 挂载伪装低优先级静默通知 + PARTIAL_WAKE_LOCK，保证熄屏与后台持续录制
 * - 输出 .m4a (AAC) 至系统公共目录 Documents/FengRecordings/
 * - 遇来电或麦克风抢占自动暂停并在恢复后继续录制同一文件
 */
class AudioRecorderService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timerJob: Job? = null

    private var mediaRecorder: MediaRecorder? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private var currentMediaStoreUri: Uri? = null
    private var currentPfd: ParcelFileDescriptor? = null
    private var currentLegacyFile: File? = null

    private var pausedByFocusLoss = false
    private var pausedByMicSilenced = false
    private var hasStartedRecorder = false

    private val mainHandler = Handler(Looper.getMainLooper())

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByFocusLoss = true
                updatePauseResumeState()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                pausedByFocusLoss = false
                updatePauseResumeState()
            }
        }
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && configs != null) {
                val activeSilenced = configs.any { it.isClientSilenced }
                if (activeSilenced != pausedByMicSilenced) {
                    pausedByMicSilenced = activeSilenced
                    mainHandler.post { updatePauseResumeState() }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (RecorderStateHolder.status.value == RecorderStatus.IDLE) {
                    startRecordingSession()
                }
            }
            ACTION_STOP -> {
                stopRecordingSession(vibrateFeedback = true)
            }
            else -> {
                if (RecorderStateHolder.status.value == RecorderStatus.IDLE) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startRecordingSession() {
        val notification = buildDisguisedNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        acquireWakeLock()

        val fileName = generateRecordingFileName()
        val recorder = createMediaRecorder()
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioSamplingRate(44_100)
            recorder.setAudioEncodingBitRate(128_000)

            configureOutputTarget(recorder, fileName)

            recorder.prepare()
            recorder.start()

            mediaRecorder = recorder
            hasStartedRecorder = true
            pausedByFocusLoss = false
            pausedByMicSilenced = false

            registerInterruptionListeners()
            RecorderStateHolder.setRecording(fileName)
            startElapsedTimer()
            vibrateStart()
        } catch (_: Exception) {
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            cleanupIncompleteOutput()
            stopRecordingSession(vibrateFeedback = false)
        }
    }

    private fun configureOutputTarget(recorder: MediaRecorder, fileName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, MIME_TYPE_M4A)
                put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_RECORDINGS_PATH)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = contentResolver.insert(collection, values)
                ?: throw IllegalStateException("Failed to create MediaStore entry")
            val pfd = contentResolver.openFileDescriptor(uri, "rw")
                ?: throw IllegalStateException("Failed to open file descriptor")
            currentMediaStoreUri = uri
            currentPfd = pfd
            recorder.setOutputFile(pfd.fileDescriptor)
        } else {
            @Suppress("DEPRECATION")
            val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            val targetDir = File(docsDir, RECORDINGS_SUBDIR).apply { mkdirs() }
            val file = File(targetDir, fileName)
            currentLegacyFile = file
            recorder.setOutputFile(file.absolutePath)
        }
    }

    private fun createMediaRecorder(): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
    }

    private fun registerInterruptionListeners() {
        val am = audioManager ?: return
        try {
            am.registerAudioRecordingCallback(recordingCallback, mainHandler)
        } catch (_: Exception) {
        }
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        } catch (_: Exception) {
        }
    }

    private fun unregisterInterruptionListeners() {
        val am = audioManager ?: return
        try {
            am.unregisterAudioRecordingCallback(recordingCallback)
        } catch (_: Exception) {
        }
        try {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } catch (_: Exception) {
        }
    }

    private fun updatePauseResumeState() {
        val recorder = mediaRecorder ?: return
        if (!hasStartedRecorder) return
        val shouldPause = pausedByFocusLoss || pausedByMicSilenced
        val currentStatus = RecorderStateHolder.status.value
        try {
            if (shouldPause && currentStatus == RecorderStatus.RECORDING) {
                recorder.pause()
                RecorderStateHolder.setPaused()
            } else if (!shouldPause && currentStatus == RecorderStatus.PAUSED) {
                recorder.resume()
                RecorderStateHolder.setResumed()
            }
        } catch (_: Exception) {
        }
    }

    private fun startElapsedTimer() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                RecorderStateHolder.incrementElapsedSecond()
            }
        }
    }

    private fun stopRecordingSession(vibrateFeedback: Boolean) {
        timerJob?.cancel()
        timerJob = null
        unregisterInterruptionListeners()

        var stopSucceeded = false
        val recorder = mediaRecorder
        mediaRecorder = null
        if (recorder != null) {
            if (hasStartedRecorder) {
                try {
                    recorder.stop()
                    stopSucceeded = true
                } catch (_: Exception) {
                    stopSucceeded = false
                }
            }
            try {
                recorder.release()
            } catch (_: Exception) {
            }
        }
        hasStartedRecorder = false

        if (stopSucceeded) {
            finalizeCompletedOutput()
        } else {
            cleanupIncompleteOutput()
        }

        val wasActive = RecorderStateHolder.status.value != RecorderStatus.IDLE
        RecorderStateHolder.setIdle()
        if (vibrateFeedback && wasActive) {
            vibrateStop()
        }

        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun finalizeCompletedOutput() {
        try {
            currentPfd?.close()
        } catch (_: Exception) {
        }
        currentPfd = null

        currentMediaStoreUri?.let { uri ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    contentResolver.update(uri, values, null, null)
                } catch (_: Exception) {
                }
            }
        }
        currentMediaStoreUri = null

        currentLegacyFile?.let { file ->
            if (file.exists() && file.length() > 0L) {
                MediaScannerConnection.scanFile(
                    this,
                    arrayOf(file.absolutePath),
                    arrayOf(MIME_TYPE_M4A),
                    null
                )
            }
        }
        currentLegacyFile = null
    }

    private fun cleanupIncompleteOutput() {
        try {
            currentPfd?.close()
        } catch (_: Exception) {
        }
        currentPfd = null

        currentMediaStoreUri?.let { uri ->
            try {
                contentResolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
        }
        currentMediaStoreUri = null

        currentLegacyFile?.let { file ->
            try {
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
        }
        currentLegacyFile = null
    }

    private fun buildDisguisedNotification(): Notification {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "后台同步服务",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "日程与时区后台数据同步"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        notificationManager.createNotificationChannel(channel)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle("后台同步运行中")
            .setContentText("日程与时区数据保持同步")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setSilent(true)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "FengSuite:RecorderWakeLock"
            )?.apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L) // 最长 6 小时安全阀
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
            wakeLock = null
        } catch (_: Exception) {
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrateStart() {
        try {
            getVibrator()?.vibrate(VibrationEffect.createOneShot(35L, 120))
        } catch (_: Exception) {
        }
    }

    private fun vibrateStop() {
        try {
            val timings = longArrayOf(0L, 35L, 65L, 35L)
            val amplitudes = intArrayOf(0, 120, 0, 120)
            getVibrator()?.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        if (RecorderStateHolder.status.value != RecorderStatus.IDLE || mediaRecorder != null) {
            stopRecordingSession(vibrateFeedback = false)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.feng.suite.feature.recorder.ACTION_START"
        const val ACTION_STOP = "com.feng.suite.feature.recorder.ACTION_STOP"
        const val CHANNEL_ID = "feng_sync_service_channel"
        const val NOTIFICATION_ID = 10021

        const val RECORDINGS_SUBDIR = "FengRecordings"
        const val MIME_TYPE_M4A = "audio/mp4"
        val RELATIVE_RECORDINGS_PATH: String =
            "${Environment.DIRECTORY_DOCUMENTS}/$RECORDINGS_SUBDIR"

        fun generateRecordingFileName(nowMillis: Long = System.currentTimeMillis()): String {
            val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            return "REC_${sdf.format(Date(nowMillis))}.m4a"
        }

        fun start(context: Context) {
            val intent = Intent(context, AudioRecorderService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (RecorderStateHolder.status.value == RecorderStatus.IDLE) return
            val intent = Intent(context, AudioRecorderService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun toggle(context: Context) {
            if (RecorderStateHolder.status.value == RecorderStatus.IDLE) {
                start(context)
            } else {
                stop(context)
            }
        }
    }
}
