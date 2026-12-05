package com.congdu.downloadall

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import android.webkit.WebView
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

sealed interface EngineState {
    data object Initializing : EngineState
    data class Ready(val ytDlpVersion: String) : EngineState
    data class Error(val message: String) : EngineState
}

class DownloadAllApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (!BuildConfig.DEBUG) {
            runCatching { WebView.setWebContentsDebuggingEnabled(false) }
        }
        com.congdu.downloadall.data.AppPreferences.init(this)
        createNotificationChannels()
        cleanupStaleTempFilesAsync()
        initEngineAsync(applicationContext)
    }

    private fun cleanupStaleTempFilesAsync() {
        appScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                // Prune orphaned staging jobs older than 2 hours
                val stagingRoot = getExternalFilesDir("staging") ?: File(cacheDir, "staging")
                stagingRoot.listFiles()?.forEach { dir ->
                    if (now - dir.lastModified() > 2 * 60 * 60 * 1000L) {
                        dir.deleteRecursively()
                    }
                }
                // Prune old downloaded update APKs older than 24 hours
                val updatesRoot = getExternalFilesDir("updates") ?: File(cacheDir, "updates")
                updatesRoot.listFiles()?.forEach { f ->
                    if (now - f.lastModified() > 24 * 60 * 60 * 1000L) {
                        f.delete()
                    }
                }
            }
        }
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
        val musicChannel = NotificationChannel(
            CHANNEL_MUSIC,
            "Trình phát nhạc",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Điều khiển phát nhạc nền và màn hình khóa"
            setShowBadge(false)
        }
        manager.createNotificationChannel(downloadChannel)
        manager.createNotificationChannel(completeChannel)
        manager.createNotificationChannel(musicChannel)
    }

    fun initEngineAsync(context: Context) {
        if (!isInitializing.compareAndSet(false, true)) return
        appScope.launch {
            try {
                ensureEngineInitializedSync(context.applicationContext)
            } finally {
                isInitializing.set(false)
            }
        }
    }

    companion object {
        private const val TAG = "DownloadAllApp"
        const val CHANNEL_DOWNLOADS = "download_all_progress"
        const val CHANNEL_COMPLETED = "download_all_completed"
        const val CHANNEL_MUSIC = "download_all_music_player"

        private val isInitializing = AtomicBoolean(false)
        private val initLock = Any()

        private val _engineState = MutableStateFlow<EngineState>(EngineState.Initializing)
        val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

        fun ensureEngineInitializedSync(context: Context): Boolean {
            if (_engineState.value is EngineState.Ready) return true
            synchronized(initLock) {
                if (_engineState.value is EngineState.Ready) return true
                _engineState.value = EngineState.Initializing
                return try {
                    val appCtx = context.applicationContext
                    YoutubeDL.getInstance().init(appCtx)
                    val version = runCatching {
                        YoutubeDL.getInstance().version(appCtx) ?: "ready"
                    }.getOrDefault("ready")
                    _engineState.value = EngineState.Ready(version)
                    true
                } catch (t: Throwable) {
                    Log.e(TAG, "Engine init failed", t)
                    _engineState.value = EngineState.Error(
                        t.message ?: t.javaClass.simpleName
                    )
                    false
                }
            }
        }

        fun updateVersion(version: String) {
            _engineState.value = EngineState.Ready(version)
        }
    }
}
