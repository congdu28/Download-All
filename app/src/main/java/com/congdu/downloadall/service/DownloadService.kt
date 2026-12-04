package com.congdu.downloadall.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.congdu.downloadall.DownloadAllApp
import com.congdu.downloadall.MainActivity
import com.congdu.downloadall.data.AudioFormat
import com.congdu.downloadall.data.CookieStorage
import com.congdu.downloadall.data.DownloadRequestConfig
import com.congdu.downloadall.data.DownloadTaskState
import com.congdu.downloadall.data.ImageDownloader
import com.congdu.downloadall.data.MediaExporter
import com.congdu.downloadall.data.MediaType
import com.congdu.downloadall.data.VideoQuality
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object DownloadStateHolder {
    private val _state = MutableStateFlow<DownloadTaskState>(DownloadTaskState.Idle)
    val state: StateFlow<DownloadTaskState> = _state.asStateFlow()

    private val _libraryRefreshSignal = MutableStateFlow(0L)
    val libraryRefreshSignal: StateFlow<Long> = _libraryRefreshSignal.asStateFlow()

    fun updateState(newState: DownloadTaskState) {
        _state.value = newState
    }

    fun notifyLibraryChanged() {
        _libraryRefreshSignal.value = System.currentTimeMillis()
    }
}

class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentJob: Job? = null
    private val isCancelledFlag = AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                isCancelledFlag.set(true)
                runCatching { YoutubeDL.getInstance().destroyProcessById(PROCESS_ID) }
                currentJob?.cancel()
                DownloadStateHolder.updateState(DownloadTaskState.Cancelled)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_URL)?.trim().orEmpty()
                // Always enter foreground immediately on startForegroundService to avoid ANR/crash
                startForegroundCompat(
                    buildProgressNotification(
                        title = "Đang chuẩn bị tải...",
                        text = url.ifEmpty { "Download All" },
                        progress = -1
                    )
                )

                if (url.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (currentJob?.isActive == true) {
                    return START_NOT_STICKY
                }

                val config = DownloadRequestConfig(
                    url = url,
                    mediaType = MediaType.entries.getOrElse(intent.getIntExtra(EXTRA_MEDIA_TYPE, 0)) { MediaType.VIDEO },
                    videoQuality = VideoQuality.entries.getOrElse(intent.getIntExtra(EXTRA_VIDEO_QUALITY, 0)) { VideoQuality.BEST },
                    audioFormat = AudioFormat.entries.getOrElse(intent.getIntExtra(EXTRA_AUDIO_FORMAT, 0)) { AudioFormat.MP3 },
                    downloadPlaylist = intent.getBooleanExtra(EXTRA_PLAYLIST, false),
                    useAria2c = intent.getBooleanExtra(EXTRA_ARIA2C, true),
                    useCookies = intent.getBooleanExtra(EXTRA_COOKIES, true)
                )
                startDownload(config)
            }
        }
        return START_NOT_STICKY
    }

    private fun startDownload(config: DownloadRequestConfig) {
        isCancelledFlag.set(false)

        DownloadStateHolder.updateState(
            DownloadTaskState.Running(
                url = config.url,
                progress = -1f,
                etaSeconds = -1L,
                statusLine = "Đang phân tích liên kết..."
            )
        )

        currentJob = serviceScope.launch {
            val baseDir = getExternalFilesDir("staging") ?: File(cacheDir, "staging")
            val stagingDir = File(baseDir, "job_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                var lastNotifUpdate = 0L

                if (config.mediaType == MediaType.IMAGE) {
                    ImageDownloader.downloadImagesToStaging(
                        context = applicationContext,
                        rawUrl = config.url,
                        stagingDir = stagingDir,
                        useCookies = config.useCookies,
                        isCancelled = isCancelledFlag
                    ) { progress, statusLine ->
                        DownloadStateHolder.updateState(
                            DownloadTaskState.Running(
                                url = config.url,
                                progress = progress,
                                etaSeconds = -1L,
                                statusLine = statusLine
                            )
                        )
                        val now = System.currentTimeMillis()
                        if (now - lastNotifUpdate >= 400L) {
                            lastNotifUpdate = now
                            val pct = if (progress >= 0f) progress.toInt().coerceIn(0, 100) else -1
                            val title = if (pct >= 0) "Đang tải ảnh ($pct%)" else "Đang phân tích ảnh..."
                            updateProgressNotification(title, statusLine, pct)
                        }
                    }
                } else {
                    if (!DownloadAllApp.ensureEngineInitializedSync(applicationContext)) {
                        val err = (DownloadAllApp.engineState.value as? com.congdu.downloadall.EngineState.Error)?.message
                            ?: "Không thể khởi tạo lõi yt-dlp"
                        DownloadStateHolder.updateState(DownloadTaskState.Failed(err))
                        showResultNotification("Tải thất bại", err)
                        return@launch
                    }

                    val request = buildYoutubeDLRequest(config, stagingDir)

                    YoutubeDL.getInstance().execute(request, PROCESS_ID) { progress, etaInSeconds, line ->
                        val cleanLine = line.trim().ifEmpty { "Đang tải..." }
                        DownloadStateHolder.updateState(
                            DownloadTaskState.Running(
                                url = config.url,
                                progress = progress,
                                etaSeconds = etaInSeconds,
                                statusLine = cleanLine
                            )
                        )
                        val now = System.currentTimeMillis()
                        if (now - lastNotifUpdate >= 500L) {
                            lastNotifUpdate = now
                            val pct = if (progress >= 0f) progress.toInt().coerceIn(0, 100) else -1
                            val title = if (pct >= 0) "Đang tải ($pct%)" else "Đang xử lý..."
                            updateProgressNotification(title, cleanLine, pct)
                        }
                    }
                }

                if (isCancelledFlag.get()) {
                    DownloadStateHolder.updateState(DownloadTaskState.Cancelled)
                    return@launch
                }

                DownloadStateHolder.updateState(
                    DownloadTaskState.Running(
                        url = config.url,
                        progress = 100f,
                        etaSeconds = 0L,
                        statusLine = "Đang lưu vào thư viện..."
                    )
                )

                val exported = MediaExporter.exportStagingFiles(
                    context = applicationContext,
                    stagingDir = stagingDir,
                    preferredMediaType = config.mediaType
                )

                if (exported.isEmpty()) {
                    val msg = "Tải xong nhưng không tìm thấy tệp đầu ra hợp lệ."
                    DownloadStateHolder.updateState(DownloadTaskState.Failed(msg))
                    showResultNotification("Tải thất bại", msg)
                } else {
                    val summary = if (exported.size == 1) {
                        exported.first()
                    } else {
                        "Đã lưu ${exported.size} tệp vào thư viện"
                    }
                    DownloadStateHolder.updateState(DownloadTaskState.Success(exported.size, summary))
                    DownloadStateHolder.notifyLibraryChanged()
                    showResultNotification("Tải hoàn tất", summary)
                }
            } catch (t: Throwable) {
                if (isCancelledFlag.get()) {
                    DownloadStateHolder.updateState(DownloadTaskState.Cancelled)
                } else {
                    Log.e(TAG, "Download error", t)
                    val rawMsg = t.message ?: "Lỗi không xác định khi tải"
                    val friendlyMsg = rawMsg.lines()
                        .lastOrNull { it.contains("ERROR:", ignoreCase = true) }
                        ?.trim()
                        ?: rawMsg.take(260)
                    DownloadStateHolder.updateState(DownloadTaskState.Failed(friendlyMsg))
                    showResultNotification("Tải thất bại", friendlyMsg)
                }
            } finally {
                runCatching { stagingDir.deleteRecursively() }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun buildYoutubeDLRequest(config: DownloadRequestConfig, stagingDir: File): YoutubeDLRequest {
        val request = YoutubeDLRequest(config.url)
        request.addOption("-o", File(stagingDir, "%(title).100B [%(id)s].%(ext)s").absolutePath)
        request.addOption("--no-mtime")
        request.addOption("--windows-filenames")

        if (!config.downloadPlaylist) {
            request.addOption("--no-playlist")
        }

        when (config.mediaType) {
            MediaType.AUDIO -> {
                request.addOption("-x")
                request.addOption("--audio-format", config.audioFormat.ytDlpValue)
                request.addOption("--audio-quality", "0")
                request.addOption("--add-metadata")
            }

            MediaType.VIDEO -> {
                request.addOption("-f", config.videoQuality.formatSpec)
                request.addOption("--merge-output-format", "mp4")
            }

            MediaType.IMAGE -> Unit
        }

        if (config.useAria2c) {
            request.addOption("--concurrent-fragments", "4")
        }

        if (config.useCookies && CookieStorage.hasCookies(applicationContext)) {
            request.addOption("--cookies", CookieStorage.getCookiesFile(applicationContext).absolutePath)
        }

        return request
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIF_PROGRESS_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_PROGRESS_ID, notification)
        }
    }

    private fun buildProgressNotification(title: String, text: String, progress: Int): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, DownloadAllApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .setProgress(100, if (progress < 0) 0 else progress, progress < 0)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Hủy", cancelIntent)
            .build()
    }

    private fun updateProgressNotification(title: String, text: String, progress: Int) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIF_PROGRESS_ID, buildProgressNotification(title, text, progress))
    }

    private fun showResultNotification(title: String, text: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val openAppIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, DownloadAllApp.CHANNEL_COMPLETED)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()
        manager.notify(NOTIF_RESULT_ID, notif)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "DownloadService"
        private const val PROCESS_ID = "download_all_active_job"
        private const val NOTIF_PROGRESS_ID = 1001
        private const val NOTIF_RESULT_ID = 1002

        const val ACTION_START = "com.congdu.downloadall.action.START"
        const val ACTION_CANCEL = "com.congdu.downloadall.action.CANCEL"

        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_MEDIA_TYPE = "extra_media_type"
        private const val EXTRA_VIDEO_QUALITY = "extra_video_quality"
        private const val EXTRA_AUDIO_FORMAT = "extra_audio_format"
        private const val EXTRA_PLAYLIST = "extra_playlist"
        private const val EXTRA_ARIA2C = "extra_aria2c"
        private const val EXTRA_COOKIES = "extra_cookies"

        fun start(context: Context, config: DownloadRequestConfig) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, config.url)
                putExtra(EXTRA_MEDIA_TYPE, config.mediaType.ordinal)
                putExtra(EXTRA_VIDEO_QUALITY, config.videoQuality.ordinal)
                putExtra(EXTRA_AUDIO_FORMAT, config.audioFormat.ordinal)
                putExtra(EXTRA_PLAYLIST, config.downloadPlaylist)
                putExtra(EXTRA_ARIA2C, config.useAria2c)
                putExtra(EXTRA_COOKIES, config.useCookies)
            }
            context.startForegroundService(intent)
        }

        fun cancel(context: Context) {
            runCatching { YoutubeDL.getInstance().destroyProcessById(PROCESS_ID) }
            runCatching {
                val intent = Intent(context, DownloadService::class.java).apply {
                    action = ACTION_CANCEL
                }
                context.startService(intent)
            }
        }
    }
}
