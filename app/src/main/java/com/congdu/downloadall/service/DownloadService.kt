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
import com.congdu.downloadall.data.AndroidMediaMuxer
import com.congdu.downloadall.data.AppPreferences
import com.congdu.downloadall.data.AudioFormat
import com.congdu.downloadall.data.CookieStorage
import com.congdu.downloadall.data.DownloadRequestConfig
import com.congdu.downloadall.data.DownloadTaskState
import com.congdu.downloadall.data.ImageDownloader
import com.congdu.downloadall.data.MediaExporter
import com.congdu.downloadall.data.MediaType
import com.congdu.downloadall.data.TikTokDownloader
import com.congdu.downloadall.data.VideoQuality
import com.congdu.downloadall.security.AppSecurity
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
                startForegroundCompat(
                    buildProgressNotification(
                        title = "Đang chuẩn bị tải...",
                        text = url.ifEmpty { "Download All" },
                        progress = -1
                    )
                )

                if (!AppSecurity.isSafeWebUrl(url)) {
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
                    audioFormat = AudioFormat.entries.getOrElse(intent.getIntExtra(EXTRA_AUDIO_FORMAT, 0)) { AudioFormat.M4A },
                    downloadPlaylist = intent.getBooleanExtra(EXTRA_PLAYLIST, false),
                    useAria2c = intent.getBooleanExtra(EXTRA_ARIA2C, true),
                    useCookies = intent.getBooleanExtra(EXTRA_COOKIES, true),
                    selectedImageUrls = intent.getStringArrayListExtra(EXTRA_SELECTED_IMAGES).orEmpty()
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
            var lastStateUpdate = 0L
            var lastNotifUpdate = 0L
            var lastReportedPct = -1

            val reportProgress: (Float, Long, String) -> Unit = { progress, eta, statusLine ->
                val now = System.currentTimeMillis()
                val pct = if (progress >= 0f) progress.toInt().coerceIn(0, 100) else -1
                val isMilestone = pct >= 98 || (pct == -1 && lastReportedPct >= 0) || (lastStateUpdate == 0L)
                // Throttle StateFlow emissions to ~4Hz (250ms) so yt-dlp's rapid stdout never causes a Compose recomposition storm!
                if (isMilestone || now - lastStateUpdate >= 250L) {
                    lastStateUpdate = now
                    lastReportedPct = pct
                    DownloadStateHolder.updateState(
                        DownloadTaskState.Running(
                            url = config.url,
                            progress = progress,
                            etaSeconds = eta,
                            statusLine = statusLine
                        )
                    )
                }
                if (now - lastNotifUpdate >= 500L) {
                    lastNotifUpdate = now
                    val title = if (pct >= 0) "Đang tải ($pct%)" else "Đang xử lý..."
                    updateProgressNotification(title, statusLine, pct)
                }
            }

            try {
                when {
                    config.mediaType == MediaType.IMAGE -> {
                        ImageDownloader.downloadImagesToStaging(
                            context = applicationContext,
                            rawUrl = config.url,
                            stagingDir = stagingDir,
                            useCookies = config.useCookies,
                            isCancelled = isCancelledFlag,
                            preselectedUrls = config.selectedImageUrls
                        ) { progress, statusLine ->
                            reportProgress(progress, -1L, statusLine)
                        }
                    }

                    TikTokDownloader.isTikTokUrl(config.url) -> {
                        val handledByDirect = runCatching {
                            TikTokDownloader.downloadToStaging(
                                rawUrl = config.url,
                                mediaType = config.mediaType,
                                stagingDir = stagingDir,
                                isCancelled = isCancelledFlag
                            ) { progress, line ->
                                reportProgress(progress, -1L, line)
                            }
                        }.getOrDefault(false)

                        if (!handledByDirect && !isCancelledFlag.get()) {
                            runYtDlpDownloadWithAutoCoreUpdate(config, stagingDir, reportProgress)
                        }
                    }

                    else -> {
                        runYtDlpDownloadWithAutoCoreUpdate(config, stagingDir, reportProgress)
                    }
                }

                if (isCancelledFlag.get()) {
                    DownloadStateHolder.updateState(DownloadTaskState.Cancelled)
                    return@launch
                }

                // CRITICAL: If user selected AUDIO mode but source only served a muxed MP4/MKV/MOV video
                // (e.g., Facebook, Instagram, Threads, X, or YouTube fallback), strip video & extract pure M4A audio!
                if (config.mediaType == MediaType.AUDIO) {
                    ensurePureAudioInStaging(stagingDir, reportProgress)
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
                    val friendlyMsg = formatFriendlyError(rawMsg)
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

    /**
     * Runs yt-dlp download; if it fails (and wasn't cancelled or offline), automatically updates
     * the yt-dlp core to the latest Stable release (throttled by a 15-min cooldown) and retries once
     * whenever a newer core version is installed.
     */
    private fun runYtDlpDownloadWithAutoCoreUpdate(
        config: DownloadRequestConfig,
        stagingDir: File,
        reportProgress: (Float, Long, String) -> Unit
    ) {
        try {
            runYtDlpDownload(config, stagingDir, reportProgress)
        } catch (firstError: Throwable) {
            if (isCancelledFlag.get() || !shouldAutoUpdateCoreForError(firstError)) {
                throw firstError
            }

            val now = System.currentTimeMillis()
            val lastAttempt = AppPreferences.getLastCoreAutoUpdateMs(applicationContext)
            if (now - lastAttempt < CORE_AUTO_UPDATE_COOLDOWN_MS) {
                throw firstError
            }
            AppPreferences.setLastCoreAutoUpdateMs(applicationContext, now)

            reportProgress(-1f, -1L, "Tải gặp lỗi — đang tự động cập nhật lõi tải mới ổn định nhất...")

            val updateOutcome = runCatching {
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    applicationContext,
                    YoutubeDL.UpdateChannel._STABLE
                )
                val ver = runCatching {
                    YoutubeDL.getInstance().version(applicationContext)
                }.getOrNull()
                if (!ver.isNullOrBlank()) {
                    DownloadAllApp.updateVersion(ver)
                }
                Pair(status, ver)
            }.getOrNull()

            if (isCancelledFlag.get()) return

            val updatedToNewVersion = updateOutcome?.first == YoutubeDL.UpdateStatus.DONE
            if (!updatedToNewVersion) {
                throw firstError
            }

            val verLabel = updateOutcome?.second?.takeIf { it.isNotBlank() }?.let { " (v$it)" } ?: ""
            stagingDir.listFiles()?.forEach { it.deleteRecursively() }
            reportProgress(-1f, -1L, "Đã cập nhật lõi tải ổn định$verLabel — đang tự động thử tải lại...")
            runYtDlpDownload(config, stagingDir, reportProgress)
        }
    }

    private fun shouldAutoUpdateCoreForError(error: Throwable): Boolean {
        val msg = error.message.orEmpty().lowercase()
        // Skip core update for pure offline/DNS/login-cookie issues where updating yt-dlp won't help
        val skipKeywords = listOf(
            "unable to resolve host",
            "no address associated with hostname",
            "network is unreachable",
            "failed to connect",
            "connection timed out",
            "login required",
            "authentication",
            "cancelled",
            "canceled"
        )
        return skipKeywords.none { msg.contains(it) }
    }

    private fun runYtDlpDownload(
        config: DownloadRequestConfig,
        stagingDir: File,
        reportProgress: (Float, Long, String) -> Unit
    ) {
        if (!DownloadAllApp.ensureEngineInitializedSync(applicationContext)) {
            val err = (DownloadAllApp.engineState.value as? com.congdu.downloadall.EngineState.Error)?.message
                ?: "Không thể khởi tạo lõi yt-dlp"
            throw IllegalStateException(err)
        }

        val isYouTube = isYouTubeUrl(config.url)
        if (isYouTube) {
            runYouTubeWithMultiClientFallback(config, stagingDir, reportProgress)
            return
        }

        // Standard single-pass download for Facebook, Instagram, Threads, X, SoundCloud, etc.
        executeStandardYtDlp(
            config = config,
            stagingDir = stagingDir,
            youtubeClientOverride = null,
            clearCache = false,
            reportProgress = reportProgress
        )
    }

    /**
     * Snaptube-inspired automatic multi-client fallback for YouTube.
     * NEVER overrides User-Agent on YouTube (fixing the HTTP 403 User-Agent mismatch bug!)
     * and rotates cleanly across 4 InnerTube player clients if one gets HTTP 403 / SABR restricted.
     */
    private fun runYouTubeWithMultiClientFallback(
        config: DownloadRequestConfig,
        stagingDir: File,
        reportProgress: (Float, Long, String) -> Unit
    ) {
        // Ordered from fastest & most reliable (no PO-Token) to broadest compatibility fallbacks
        val clientStrategies = listOf(
            "tv_simply,android_vr",
            null, // yt-dlp's own latest default client
            "ios,mweb",
            "web_embedded,tv"
        )

        var lastError: Throwable? = null

        clientStrategies.forEachIndexed { idx, clientSpec ->
            if (isCancelledFlag.get()) return
            stagingDir.listFiles()?.forEach { it.deleteRecursively() }

            if (idx > 0) {
                reportProgress(
                    -1f,
                    -1L,
                    "YouTube đang chặn kênh trước, tự động chuyển kênh dự phòng (${idx + 1}/${clientStrategies.size})..."
                )
            }

            try {
                // For YouTube HD/2K/4K single videos: try split-stream + native Android MediaMuxer first
                if (config.mediaType == MediaType.VIDEO && !config.downloadPlaylist) {
                    val muxedOk = tryDownloadAndMuxSplitStreams(
                        config = config,
                        stagingDir = stagingDir,
                        youtubeClientOverride = clientSpec,
                        clearCache = idx > 0,
                        reportProgress = reportProgress
                    )
                    if (muxedOk || isCancelledFlag.get()) return
                    stagingDir.listFiles()?.forEach { it.deleteRecursively() }
                }

                // Single-stream (Audio or fallback muxed Video)
                executeStandardYtDlp(
                    config = config,
                    stagingDir = stagingDir,
                    youtubeClientOverride = clientSpec,
                    clearCache = idx > 0,
                    reportProgress = reportProgress
                )

                val hasOutput = stagingDir.listFiles()?.any {
                    it.isFile && it.length() > 1024 && !it.name.endsWith(".part")
                } == true
                if (hasOutput) return
            } catch (t: Throwable) {
                if (isCancelledFlag.get()) return
                Log.w(TAG, "YouTube client [$clientSpec] failed: ${t.message}")
                lastError = t
            }
        }

        throw lastError ?: IllegalStateException("Không thể tải từ YouTube sau khi thử tất cả các kênh dự phòng.")
    }

    private fun executeStandardYtDlp(
        config: DownloadRequestConfig,
        stagingDir: File,
        youtubeClientOverride: String?,
        clearCache: Boolean,
        reportProgress: (Float, Long, String) -> Unit
    ) {
        val request = buildBaseYtDlpRequest(config, youtubeClientOverride, clearCache)
        request.addOption("-o", File(stagingDir, "%(title).100B [%(id)s].%(ext)s").absolutePath)

        when (config.mediaType) {
            MediaType.AUDIO -> {
                request.addOption("-f", config.audioFormat.formatSpec)
            }

            MediaType.VIDEO -> {
                request.addOption("-f", config.videoQuality.singleFormatSpec)
            }

            MediaType.IMAGE -> Unit
        }

        YoutubeDL.getInstance().execute(request, PROCESS_ID) { progress, etaInSeconds, line ->
            val cleanLine = line.trim().ifEmpty { "Đang tải..." }
            reportProgress(progress, etaInSeconds, cleanLine)
        }
    }

    /**
     * Downloads video (MP4) + audio (M4A) using yt-dlp's comma `,` selector (no FFmpeg needed!)
     * and losslessly merges them using Android's built-in MediaMuxer.
     */
    private fun tryDownloadAndMuxSplitStreams(
        config: DownloadRequestConfig,
        stagingDir: File,
        youtubeClientOverride: String?,
        clearCache: Boolean,
        reportProgress: (Float, Long, String) -> Unit
    ): Boolean {
        val tempDir = File(stagingDir, "streams").apply { mkdirs() }
        return try {
            val request = buildBaseYtDlpRequest(config, youtubeClientOverride, clearCache)
            request.addOption("-o", File(tempDir, "%(title).90B [%(id)s].f%(format_id)s.%(ext)s").absolutePath)
            val splitSelector = "${config.videoQuality.splitVideoSpec},bestaudio[ext=m4a]/bestaudio[acodec^=mp4a]"
            request.addOption("-f", splitSelector)

            YoutubeDL.getInstance().execute(request, PROCESS_ID) { progress, etaInSeconds, line ->
                val cleanLine = line.trim().ifEmpty { "Đang tải luồng HD..." }
                reportProgress(progress, etaInSeconds, cleanLine)
            }

            if (isCancelledFlag.get()) return false

            val downloaded = tempDir.listFiles()?.filter { it.isFile && it.length() > 1024 && !it.name.endsWith(".part") }.orEmpty()
            val audioFile = downloaded.firstOrNull { it.extension.lowercase() in setOf("m4a", "aac") }
            val videoFile = downloaded.firstOrNull { it != audioFile && it.extension.lowercase() in setOf("mp4", "webm", "mkv") }

            if (videoFile != null && audioFile != null) {
                reportProgress(98f, 0L, "Đang ghép video + âm thanh (MediaMuxer)...")
                val baseTitle = videoFile.nameWithoutExtension.replace(Regex("""\.f\d+$"""), "")
                val mergedOut = File(stagingDir, "$baseTitle.mp4")
                val ok = AndroidMediaMuxer.muxVideoAndAudio(videoFile, audioFile, mergedOut)
                if (ok && mergedOut.exists() && mergedOut.length() > 1024) {
                    tempDir.deleteRecursively()
                    return true
                }
            }
            false
        } catch (t: Throwable) {
            Log.w(TAG, "Split-stream mux failed on client [$youtubeClientOverride]: ${t.message}")
            false
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private fun buildBaseYtDlpRequest(
        config: DownloadRequestConfig,
        youtubeClientOverride: String?,
        clearCache: Boolean
    ): YoutubeDLRequest {
        val request = YoutubeDLRequest(config.url)
        request.addOption("--no-mtime")
        request.addOption("--windows-filenames")
        request.addOption("--force-ipv4")
        request.addOption("--geo-bypass")
        request.addOption("--retries", "3")
        request.addOption("--fragment-retries", "3")

        if (clearCache) {
            request.addOption("--rm-cache-dir")
        }

        val lower = config.url.lowercase()
        when {
            isYouTubeUrl(config.url) -> {
                // CRITICAL: NEVER pass a custom --user-agent on YouTube!
                // yt-dlp MUST send the exact matching User-Agent for each InnerTube client or googlevideo returns HTTP 403.
                request.addOption("--http-chunk-size", "10M")
                if (!youtubeClientOverride.isNullOrBlank()) {
                    request.addOption("--extractor-args", "youtube:player_client=$youtubeClientOverride")
                }
            }

            lower.contains("tiktok.com") -> {
                request.addOption("--extractor-args", "tiktok:api_hostname=api22-normal-c-alisg.tiktokv.com")
            }
        }

        if (!config.downloadPlaylist) {
            request.addOption("--no-playlist")
        }

        if (config.useAria2c) {
            request.addOption("--concurrent-fragments", "4")
        }

        if (config.useCookies && CookieStorage.hasCookies(applicationContext)) {
            request.addOption("--cookies", CookieStorage.getCookiesFile(applicationContext).absolutePath)
        }

        return request
    }

    private fun ensurePureAudioInStaging(
        stagingDir: File,
        reportProgress: (Float, Long, String) -> Unit
    ) {
        val videoContainerExts = setOf("mp4", "mov", "3gp", "m4v")
        val files = stagingDir.listFiles()?.filter { it.isFile && it.length() > 1024 }.orEmpty()
        for (file in files) {
            val ext = file.extension.lowercase()
            if (ext in videoContainerExts) {
                reportProgress(96f, 0L, "Đang tách riêng luồng âm thanh (M4A)...")
                val m4aOut = File(stagingDir, "${file.nameWithoutExtension}.m4a")
                val extracted = AndroidMediaMuxer.extractAudioTrackToM4a(file, m4aOut)
                if (extracted) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    private fun isYouTubeUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("youtube.com") || lower.contains("youtu.be")
    }

    private fun formatFriendlyError(rawMsg: String): String {
        val lower = rawMsg.lowercase()
        return when {
            lower.contains("http error 403") ->
                "YouTube từ chối luồng tải (HTTP 403). Hãy vào Cài đặt → Cập nhật lõi yt-dlp (Nightly) hoặc Đăng nhập Cookie YouTube rồi thử lại."
            lower.contains("ip address is blocked") ->
                "Nền tảng đang chặn IP Wi-Fi hiện tại. Hãy thử chuyển sang 4G/5G hoặc bật Cookie đăng nhập trong mục Cài đặt."
            lower.contains("sign in to confirm") || lower.contains("not a bot") ->
                "YouTube yêu cầu xác minh tài khoản trên IP này. Hãy vào Cài đặt → Đăng nhập Cookie YouTube hoặc đổi mạng 4G/5G."
            lower.contains("login required") || lower.contains("cookies") ->
                "Bài viết này yêu cầu đăng nhập. Hãy vào Cài đặt → Quản lý Cookie để đăng nhập 1 lần rồi thử lại."
            else -> rawMsg.lines()
                .lastOrNull { it.contains("ERROR:", ignoreCase = true) }
                ?.trim()
                ?: rawMsg.take(260)
        }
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
        private const val CORE_AUTO_UPDATE_COOLDOWN_MS = 15L * 60L * 1000L

        const val ACTION_START = "com.congdu.downloadall.action.START"
        const val ACTION_CANCEL = "com.congdu.downloadall.action.CANCEL"

        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_MEDIA_TYPE = "extra_media_type"
        private const val EXTRA_VIDEO_QUALITY = "extra_video_quality"
        private const val EXTRA_AUDIO_FORMAT = "extra_audio_format"
        private const val EXTRA_PLAYLIST = "extra_playlist"
        private const val EXTRA_ARIA2C = "extra_aria2c"
        private const val EXTRA_COOKIES = "extra_cookies"
        private const val EXTRA_SELECTED_IMAGES = "extra_selected_images"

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
                if (config.selectedImageUrls.isNotEmpty()) {
                    putStringArrayListExtra(EXTRA_SELECTED_IMAGES, ArrayList(config.selectedImageUrls))
                }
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
