package com.congdu.downloadall

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.util.Log
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface EngineState {
    data object Initializing : EngineState
    data class Ready(val ytDlpVersion: String) : EngineState
    data class Error(val message: String) : EngineState
}

class DownloadAllApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        initEngine()
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val downloadChannel = NotificationChannel(
            CHANNEL_DOWNLOADS,
            "Tiến trình tải xuống",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Hiển thị tiến độ tải video và nhạc"
            setShowBadge(false)
        }
        val completeChannel = NotificationChannel(
            CHANNEL_COMPLETED,
            "Hoàn tất tải xuống",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Thông báo khi tải xong hoặc có lỗi"
        }
        manager.createNotificationChannel(downloadChannel)
        manager.createNotificationChannel(completeChannel)
    }

    fun initEngine() {
        appScope.launch {
            _engineState.value = EngineState.Initializing
            try {
                YoutubeDL.getInstance().init(this@DownloadAllApp)
                FFmpeg.getInstance().init(this@DownloadAllApp)
                runCatching { Aria2c.getInstance().init(this@DownloadAllApp) }
                    .onFailure { Log.w(TAG, "Aria2c init failed (optional)", it) }
                val version = runCatching {
                    YoutubeDL.getInstance().version(this@DownloadAllApp) ?: "unknown"
                }.getOrDefault("unknown")
                _engineState.value = EngineState.Ready(version)
            } catch (e: Exception) {
                Log.e(TAG, "Engine init failed", e)
                _engineState.value = EngineState.Error(e.message ?: "Không thể khởi tạo yt-dlp")
            }
        }
    }

    companion object {
        private const val TAG = "DownloadAllApp"
        const val CHANNEL_DOWNLOADS = "download_all_progress"
        const val CHANNEL_COMPLETED = "download_all_completed"

        private val _engineState = MutableStateFlow<EngineState>(EngineState.Initializing)
        val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

        fun updateVersion(version: String) {
            _engineState.value = EngineState.Ready(version)
        }
    }
}
