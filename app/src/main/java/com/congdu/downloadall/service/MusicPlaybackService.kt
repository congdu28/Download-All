package com.congdu.downloadall.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.congdu.downloadall.DownloadAllApp
import com.congdu.downloadall.MainActivity
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.data.LibraryThumbnailCache
import com.congdu.downloadall.data.LinkPreviewFetcher
import com.congdu.downloadall.data.ResolvedPreviewStream
import com.congdu.downloadall.data.StreamPreviewResolver
import android.net.Uri
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class MusicPlayerState(
    val playlist: List<DownloadedMediaItem> = emptyList(),
    val currentIndex: Int = -1,
    val title: String = "",
    val artist: String = "Download All",
    val albumArt: Bitmap? = null,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val durationMs: Int = 0,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val hiFiBoostEnabled: Boolean = true,
    val streamQualityLabel: String? = null,
    val errorMessage: String? = null
) {
    val currentItem: DownloadedMediaItem?
        get() = playlist.getOrNull(currentIndex)

    val hasActiveTrack: Boolean
        get() = currentItem != null
}

object MusicPlayerController {
    private val _state = MutableStateFlow(MusicPlayerState())
    val state: StateFlow<MusicPlayerState> = _state.asStateFlow()

    // Isolated high-frequency flows so progress & timer ticks NEVER recompose MainScreen or heavy player UI!
    private val _positionMs = MutableStateFlow(0)
    val positionMs: StateFlow<Int> = _positionMs.asStateFlow()

    private val _sleepTimerRemainingSec = MutableStateFlow(0L)
    val sleepTimerRemainingSec: StateFlow<Long> = _sleepTimerRemainingSec.asStateFlow()

    internal val positionSubscriberCount: StateFlow<Int>
        get() = _positionMs.subscriptionCount

    @Volatile
    internal var pendingPlaylist: List<DownloadedMediaItem> = emptyList()

    @Volatile
    internal var pendingStartIndex: Int = 0

    internal fun updateState(transform: (MusicPlayerState) -> MusicPlayerState) {
        _state.update(transform)
    }

    internal fun updatePositionMs(posMs: Int) {
        _positionMs.value = posMs.coerceAtLeast(0)
    }

    internal fun updateSleepTimerRemainingSec(sec: Long) {
        _sleepTimerRemainingSec.value = sec.coerceAtLeast(0L)
    }

    internal fun reset() {
        _state.value = MusicPlayerState()
        _positionMs.value = 0
        _sleepTimerRemainingSec.value = 0L
    }

    fun playPlaylist(context: Context, playlist: List<DownloadedMediaItem>, startIndex: Int) {
        if (playlist.isEmpty()) return
        pendingPlaylist = playlist
        pendingStartIndex = startIndex.coerceIn(0, playlist.lastIndex)
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_PLAY_QUEUE
        }
        context.startForegroundService(intent)
    }

    fun togglePlayPause(context: Context) = sendAction(context, MusicPlaybackService.ACTION_TOGGLE_PLAY_PAUSE)

    fun pauseIfPlaying(context: Context) {
        if (_state.value.isPlaying) {
            sendAction(context, MusicPlaybackService.ACTION_PAUSE)
        }
    }

    fun next(context: Context) = sendAction(context, MusicPlaybackService.ACTION_NEXT)

    fun previous(context: Context) = sendAction(context, MusicPlaybackService.ACTION_PREVIOUS)

    fun playAtIndex(context: Context, index: Int) {
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_PLAY_INDEX
            putExtra(MusicPlaybackService.EXTRA_INDEX, index)
        }
        runCatching { context.startService(intent) }
    }

    fun seekTo(context: Context, positionMs: Int) {
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_SEEK_TO
            putExtra(MusicPlaybackService.EXTRA_POSITION_MS, positionMs.coerceAtLeast(0))
        }
        runCatching { context.startService(intent) }
    }

    fun seekBy(context: Context, deltaMs: Int) {
        if (!_state.value.hasActiveTrack) return
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_SEEK_BY
            putExtra(MusicPlaybackService.EXTRA_DELTA_MS, deltaMs)
        }
        runCatching { context.startService(intent) }
    }

    fun toggleShuffle(context: Context) = sendAction(context, MusicPlaybackService.ACTION_TOGGLE_SHUFFLE)

    fun toggleHiFiBoost(context: Context) = sendAction(context, MusicPlaybackService.ACTION_TOGGLE_HIFI)

    fun cycleRepeatMode(context: Context) = sendAction(context, MusicPlaybackService.ACTION_CYCLE_REPEAT)

    fun setPlaybackSpeed(context: Context, speed: Float) {
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_SET_SPEED
            putExtra(MusicPlaybackService.EXTRA_SPEED, speed)
        }
        runCatching { context.startService(intent) }
    }

    fun setSleepTimerMinutes(context: Context, minutes: Int) {
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_SET_SLEEP_TIMER
            putExtra(MusicPlaybackService.EXTRA_TIMER_MINUTES, minutes)
        }
        runCatching { context.startService(intent) }
    }

    fun stop(context: Context) = sendAction(context, MusicPlaybackService.ACTION_STOP)

    private fun sendAction(context: Context, action: String) {
        if (!_state.value.hasActiveTrack && action != MusicPlaybackService.ACTION_STOP) return
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            this.action = action
        }
        runCatching { context.startService(intent) }
    }
}

class MusicPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var audioManager: AudioManager
    private lateinit var mediaSession: MediaSession
    private var audioFocusRequest: AudioFocusRequest? = null
    private var mediaPlayer: MediaPlayer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var metadataJob: Job? = null
    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var resumeOnFocusGain = false
    private var hasAudioFocus = false
    private var isNoisyReceiverRegistered = false
    private var hasModifiedPlaybackSpeed = false
    private var retriedExpiredUrl: String? = null

    private data class CachedStreamEntry(
        val stream: ResolvedPreviewStream,
        val cachedAtMs: Long
    )

    private val streamCache = ConcurrentHashMap<String, CachedStreamEntry>()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pausePlayback(userInitiated = true)
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Another app (YouTube, TikTok, Spotify, etc.) took audio focus -> pause cleanly!
                hasAudioFocus = false
                resumeOnFocusGain = false
                pausePlayback(userInitiated = false)
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // Phone call / short interruption -> pause and resume when finished
                hasAudioFocus = false
                resumeOnFocusGain = MusicPlayerController.state.value.isPlaying
                pausePlayback(userInitiated = false)
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Notification / GPS voice -> lower volume smoothly
                runCatching { mediaPlayer?.setVolume(0.25f, 0.25f) }
            }

            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resumePlayback()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        setupMediaSession()
        registerNoisyReceiver()
    }

    private fun setupMediaSession() {
        mediaSession = MediaSession(this, "DownloadAllMusicSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = resumePlayback()
                override fun onPause() = pausePlayback(userInitiated = true)
                override fun onSkipToNext() = skipToNext(fromAutoComplete = false)
                override fun onSkipToPrevious() = skipToPrevious()
                override fun onSeekTo(pos: Long) = seekToPosition(pos.toInt())
                override fun onStop() = stopAndCleanup()
            })
            isActive = true
        }
    }

    private fun registerNoisyReceiver() {
        if (isNoisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(noisyReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(noisyReceiver, filter)
        }
        isNoisyReceiverRegistered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_QUEUE -> {
                val list = MusicPlayerController.pendingPlaylist
                val idx = MusicPlayerController.pendingStartIndex
                if (list.isEmpty()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                MusicPlayerController.updateState {
                    it.copy(
                        playlist = list,
                        currentIndex = idx,
                        errorMessage = null
                    )
                }
                enterForegroundWithNotification()
                loadAndPlayIndex(idx)
            }

            ACTION_TOGGLE_PLAY_PAUSE -> {
                if (MusicPlayerController.state.value.isPlaying) {
                    pausePlayback(userInitiated = true)
                } else {
                    resumePlayback()
                }
            }

            ACTION_PAUSE -> pausePlayback(userInitiated = true)
            ACTION_NEXT -> skipToNext(fromAutoComplete = false)
            ACTION_PREVIOUS -> skipToPrevious()
            ACTION_PLAY_INDEX -> {
                val idx = intent.getIntExtra(EXTRA_INDEX, -1)
                val size = MusicPlayerController.state.value.playlist.size
                if (idx in 0 until size) {
                    loadAndPlayIndex(idx)
                }
            }

            ACTION_SEEK_TO -> {
                val pos = intent.getIntExtra(EXTRA_POSITION_MS, 0)
                seekToPosition(pos)
            }

            ACTION_SEEK_BY -> {
                val delta = intent.getIntExtra(EXTRA_DELTA_MS, 0)
                val currentPos = runCatching { mediaPlayer?.currentPosition }.getOrNull()
                    ?: MusicPlayerController.positionMs.value
                seekToPosition(currentPos + delta)
            }

            ACTION_TOGGLE_SHUFFLE -> {
                MusicPlayerController.updateState { it.copy(shuffleEnabled = !it.shuffleEnabled) }
            }

            ACTION_TOGGLE_HIFI -> {
                val next = !MusicPlayerController.state.value.hiFiBoostEnabled
                MusicPlayerController.updateState { it.copy(hiFiBoostEnabled = next) }
                applyHiFiAudioEffects(next)
            }

            ACTION_CYCLE_REPEAT -> {
                MusicPlayerController.updateState {
                    val nextMode = when (it.repeatMode) {
                        RepeatMode.OFF -> RepeatMode.ALL
                        RepeatMode.ALL -> RepeatMode.ONE
                        RepeatMode.ONE -> RepeatMode.OFF
                    }
                    it.copy(repeatMode = nextMode)
                }
            }

            ACTION_SET_SPEED -> {
                val speed = intent.getFloatExtra(EXTRA_SPEED, 1.0f).coerceIn(0.25f, 3.0f)
                MusicPlayerController.updateState { it.copy(playbackSpeed = speed) }
                applyPlaybackSpeed(speed)
                updateMediaSessionState()
            }

            ACTION_SET_SLEEP_TIMER -> {
                val minutes = intent.getIntExtra(EXTRA_TIMER_MINUTES, 0)
                startSleepTimer(minutes)
            }

            ACTION_STOP -> stopAndCleanup()
        }
        return START_NOT_STICKY
    }

    private fun loadAndPlayIndex(index: Int) {
        val state = MusicPlayerController.state.value
        val item = state.playlist.getOrNull(index) ?: return

        resolveJob?.cancel()
        prefetchJob?.cancel()
        retriedExpiredUrl = null
        releaseMediaPlayer()

        val fallbackTitle = if (item.isOnlineStream) {
            item.displayName.ifBlank { "Đang tải bài hát..." }
        } else {
            LibraryThumbnailCache.cleanTrackTitle(item.displayName)
        }
        val initialArtist = if (item.isOnlineStream) {
            item.onlineAuthor?.takeIf { it.isNotBlank() } ?: "YouTube Music"
        } else {
            "Download All"
        }

        MusicPlayerController.updateState {
            it.copy(
                currentIndex = index,
                title = fallbackTitle,
                artist = initialArtist,
                albumArt = null,
                isPlaying = false,
                isPreparing = true,
                durationMs = 0,
                streamQualityLabel = null,
                errorMessage = null
            )
        }
        MusicPlayerController.updatePositionMs(0)
        updateMediaSessionMetadata()
        updateMediaSessionState()
        updateNotification()

        // Extract artwork / metadata in background
        metadataJob?.cancel()
        metadataJob = serviceScope.launch {
            if (item.isOnlineStream) {
                val thumbUrl = item.onlineThumbnailUrl
                val artBmp = if (!thumbUrl.isNullOrBlank()) {
                    LinkPreviewFetcher.loadThumbnail(applicationContext, thumbUrl, maxWidth = 640)
                } else null
                if (MusicPlayerController.state.value.currentItem?.uri == item.uri && artBmp != null) {
                    MusicPlayerController.updateState { it.copy(albumArt = artBmp) }
                    updateMediaSessionMetadata()
                    updateNotification()
                }
            } else {
                val extracted = withContext(Dispatchers.IO) { extractAudioMetadata(item) }
                if (MusicPlayerController.state.value.currentItem?.uri == item.uri) {
                    MusicPlayerController.updateState {
                        it.copy(
                            title = extracted.title ?: fallbackTitle,
                            artist = extracted.artist ?: "Download All",
                            albumArt = extracted.albumArt
                        )
                    }
                    updateMediaSessionMetadata()
                    updateNotification()
                }
            }
        }

        if (!requestAudioFocus()) {
            MusicPlayerController.updateState {
                it.copy(isPreparing = false, errorMessage = "Không thể chiếm quyền phát âm thanh")
            }
            return
        }

        val sourceUrl = item.onlineSourceUrl
        if (!sourceUrl.isNullOrBlank()) {
            resolveJob = serviceScope.launch {
                val result = getOrResolveOnlineStream(sourceUrl, forceRefresh = false)
                if (!isActive || MusicPlayerController.state.value.currentItem?.uri != item.uri) return@launch
                result.onSuccess { resolved ->
                    startMediaPlayer(item = item, onlineStream = resolved, seekAfterPrepareMs = 0)
                }.onFailure { err ->
                    MusicPlayerController.updateState {
                        it.copy(
                            isPreparing = false,
                            isPlaying = false,
                            errorMessage = err.message ?: "Không thể phát bài hát trực tuyến này"
                        )
                    }
                    updateMediaSessionState()
                    updateNotification()
                }
            }
        } else {
            startMediaPlayer(item = item, onlineStream = null, seekAfterPrepareMs = 0)
        }
    }

    private suspend fun getOrResolveOnlineStream(
        sourceUrl: String,
        forceRefresh: Boolean
    ): Result<ResolvedPreviewStream> {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = streamCache[sourceUrl]
            if (cached != null && now - cached.cachedAtMs < STREAM_CACHE_TTL_MS) {
                return Result.success(cached.stream)
            }
        } else {
            streamCache.remove(sourceUrl)
        }
        val res = StreamPreviewResolver.resolve(applicationContext, sourceUrl, preferAudio = true)
        res.onSuccess { stream ->
            if (streamCache.size >= 24) {
                val oldestKey = streamCache.entries.minByOrNull { it.value.cachedAtMs }?.key
                if (oldestKey != null) streamCache.remove(oldestKey)
            }
            streamCache[sourceUrl] = CachedStreamEntry(stream, System.currentTimeMillis())
        }
        return res
    }

    private fun prefetchNextOnlineTrack() {
        val st = MusicPlayerController.state.value
        if (st.playlist.size <= 1) return
        val nextIdx = if (st.currentIndex < st.playlist.lastIndex) st.currentIndex + 1 else 0
        val nextItem = st.playlist.getOrNull(nextIdx) ?: return
        val nextUrl = nextItem.onlineSourceUrl ?: return
        val cached = streamCache[nextUrl]
        if (cached != null && System.currentTimeMillis() - cached.cachedAtMs < STREAM_CACHE_TTL_MS) return

        prefetchJob?.cancel()
        prefetchJob = serviceScope.launch(Dispatchers.IO) {
            // Delay slightly so current track buffers smoothly first
            delay(4_000L)
            if (!isActive) return@launch
            getOrResolveOnlineStream(nextUrl, forceRefresh = false)
        }
    }

    private fun startMediaPlayer(
        item: DownloadedMediaItem,
        onlineStream: ResolvedPreviewStream?,
        seekAfterPrepareMs: Int
    ) {
        releaseMediaPlayer()
        val mp = MediaPlayer()
        mediaPlayer = mp
        hasModifiedPlaybackSpeed = false
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            if (onlineStream != null) {
                mp.setDataSource(applicationContext, Uri.parse(onlineStream.streamUrl), onlineStream.headers)
            } else {
                mp.setDataSource(applicationContext, item.uri)
            }
            mp.setOnPreparedListener { player ->
                val dur = player.duration.coerceAtLeast(0)
                val startPos = if (seekAfterPrepareMs > 0 && dur > 0) {
                    seekAfterPrepareMs.coerceIn(0, dur)
                } else 0
                if (startPos > 0) {
                    runCatching { player.seekTo(startPos) }
                }
                MusicPlayerController.updatePositionMs(startPos)
                MusicPlayerController.updateState {
                    it.copy(
                        isPreparing = false,
                        durationMs = dur,
                        isPlaying = true,
                        streamQualityLabel = onlineStream?.qualityLabel,
                        errorMessage = null
                    )
                }
                val speed = MusicPlayerController.state.value.playbackSpeed
                if (speed != 1.0f) {
                    applyPlaybackSpeed(speed)
                }
                applyHiFiAudioEffects(MusicPlayerController.state.value.hiFiBoostEnabled)
                player.start()
                startProgressLoop()
                updateMediaSessionMetadata()
                updateMediaSessionState()
                updateNotification()
                if (onlineStream != null) {
                    prefetchNextOnlineTrack()
                }
            }
            mp.setOnCompletionListener {
                handleTrackCompleted()
            }
            mp.setOnErrorListener { _, _, _ ->
                // Auto-recover once if an online YouTube CDN URL expired during a long pause
                val srcUrl = item.onlineSourceUrl
                if (!srcUrl.isNullOrBlank() && retriedExpiredUrl != srcUrl) {
                    retriedExpiredUrl = srcUrl
                    val resumePos = MusicPlayerController.positionMs.value
                    MusicPlayerController.updateState {
                        it.copy(isPreparing = true, isPlaying = false, errorMessage = null)
                    }
                    resolveJob?.cancel()
                    resolveJob = serviceScope.launch {
                        val refreshed = getOrResolveOnlineStream(srcUrl, forceRefresh = true)
                        if (!isActive || MusicPlayerController.state.value.currentItem?.uri != item.uri) return@launch
                        refreshed.onSuccess { freshStream ->
                            startMediaPlayer(item = item, onlineStream = freshStream, seekAfterPrepareMs = resumePos)
                        }.onFailure { err ->
                            MusicPlayerController.updateState {
                                it.copy(
                                    isPreparing = false,
                                    isPlaying = false,
                                    errorMessage = err.message ?: "Luồng nhạc bị gián đoạn, hãy thử lại"
                                )
                            }
                            updateMediaSessionState()
                            updateNotification()
                        }
                    }
                    return@setOnErrorListener true
                }
                MusicPlayerController.updateState {
                    it.copy(
                        isPreparing = false,
                        isPlaying = false,
                        errorMessage = if (item.isOnlineStream) "Không thể phát luồng nhạc trực tuyến này" else "Không thể phát tệp âm thanh này"
                    )
                }
                updateMediaSessionState()
                updateNotification()
                true
            }
            mp.prepareAsync()
        }.onFailure { err ->
            MusicPlayerController.updateState {
                it.copy(
                    isPreparing = false,
                    isPlaying = false,
                    errorMessage = err.message ?: "Lỗi phát tệp âm thanh"
                )
            }
            updateMediaSessionState()
            updateNotification()
        }
    }

    private fun handleTrackCompleted() {
        val st = MusicPlayerController.state.value
        when (st.repeatMode) {
            RepeatMode.ONE -> {
                runCatching {
                    mediaPlayer?.seekTo(0)
                    mediaPlayer?.start()
                }
                MusicPlayerController.updatePositionMs(0)
                MusicPlayerController.updateState { it.copy(isPlaying = true) }
                updateMediaSessionState()
            }

            RepeatMode.ALL, RepeatMode.OFF -> {
                skipToNext(fromAutoComplete = true)
            }
        }
    }

    private fun skipToNext(fromAutoComplete: Boolean) {
        val st = MusicPlayerController.state.value
        if (st.playlist.isEmpty()) return

        val nextIdx = when {
            st.shuffleEnabled && st.playlist.size > 1 -> {
                val candidates = st.playlist.indices.filter { it != st.currentIndex }
                candidates.random()
            }

            st.currentIndex < st.playlist.lastIndex -> st.currentIndex + 1

            st.repeatMode == RepeatMode.ALL || !fromAutoComplete -> 0

            else -> {
                // Reached end of playlist with Repeat OFF
                MusicPlayerController.updatePositionMs(st.durationMs)
                MusicPlayerController.updateState {
                    it.copy(isPlaying = false)
                }
                stopProgressLoop()
                setAudioEffectsActive(false)
                updateMediaSessionState()
                updateNotification()
                return
            }
        }
        loadAndPlayIndex(nextIdx)
    }

    private fun skipToPrevious() {
        val st = MusicPlayerController.state.value
        if (st.playlist.isEmpty()) return
        if (st.playlist.size == 1) {
            seekToPosition(0)
            return
        }
        val prevIdx = if (st.currentIndex > 0) st.currentIndex - 1 else st.playlist.lastIndex
        loadAndPlayIndex(prevIdx)
    }

    private fun resumePlayback() {
        val mp = mediaPlayer
        if (mp == null) {
            val idx = MusicPlayerController.state.value.currentIndex
            if (idx >= 0) loadAndPlayIndex(idx)
            return
        }
        if (!requestAudioFocus()) return
        runCatching {
            mp.setVolume(1.0f, 1.0f)
            mp.start()
            val speed = MusicPlayerController.state.value.playbackSpeed
            if (speed != 1.0f || hasModifiedPlaybackSpeed) {
                applyPlaybackSpeed(speed)
            }
            if (MusicPlayerController.state.value.hiFiBoostEnabled) {
                if (bassBoost == null && loudnessEnhancer == null) {
                    applyHiFiAudioEffects(true)
                } else {
                    setAudioEffectsActive(true)
                }
            }
            MusicPlayerController.updateState { it.copy(isPlaying = true) }
            startProgressLoop()
            updateMediaSessionState()
            updateNotification()
        }
    }

    private fun pausePlayback(userInitiated: Boolean) {
        if (userInitiated) {
            resumeOnFocusGain = false
        }
        val pos = runCatching { mediaPlayer?.currentPosition }.getOrNull()
        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        }
        stopProgressLoop()
        setAudioEffectsActive(false)
        if (pos != null) {
            MusicPlayerController.updatePositionMs(pos)
        }
        MusicPlayerController.updateState { it.copy(isPlaying = false) }
        updateMediaSessionState()
        updateNotification()
    }

    private fun seekToPosition(posMs: Int) {
        val dur = MusicPlayerController.state.value.durationMs
        val clamped = posMs.coerceIn(0, dur.coerceAtLeast(0))
        runCatching { mediaPlayer?.seekTo(clamped) }
        MusicPlayerController.updatePositionMs(clamped)
        updateMediaSessionState()
    }

    private fun applyPlaybackSpeed(speed: Float) {
        val mp = mediaPlayer ?: return
        if (speed == 1.0f && !hasModifiedPlaybackSpeed) return
        runCatching {
            val wasPlaying = mp.isPlaying
            val params = mp.playbackParams
            params.speed = speed
            mp.playbackParams = params
            hasModifiedPlaybackSpeed = (speed != 1.0f)
            if (!wasPlaying && mp.isPlaying) {
                mp.pause()
            }
        }
    }

    private fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            MusicPlayerController.updateSleepTimerRemainingSec(0L)
            return
        }
        var remaining = minutes * 60L
        MusicPlayerController.updateSleepTimerRemainingSec(remaining)
        sleepTimerJob = serviceScope.launch {
            while (remaining > 0L && isActive) {
                delay(1000L)
                remaining--
                MusicPlayerController.updateSleepTimerRemainingSec(remaining)
            }
            if (remaining <= 0L) {
                pausePlayback(userInitiated = true)
            }
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = serviceScope.launch {
            // Only poll MediaPlayer while an active UI collector is observing (0 CPU wakeups when screen off / background!)
            MusicPlayerController.positionSubscriberCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collectLatest { hasObservers ->
                    if (!hasObservers) return@collectLatest
                    while (isActive) {
                        val mp = mediaPlayer
                        if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
                            val pos = runCatching { mp.currentPosition }.getOrDefault(0).coerceAtLeast(0)
                            MusicPlayerController.updatePositionMs(pos)
                        } else {
                            break
                        }
                        delay(500L)
                    }
                }
        }
    }

    private fun stopProgressLoop() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()
        audioFocusRequest = req
        val granted = audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hasAudioFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        hasAudioFocus = false
    }

    private fun updateMediaSessionMetadata() {
        val st = MusicPlayerController.state.value
        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, st.title.ifBlank { "Download All" })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, st.artist.ifBlank { "Download All" })
            .putLong(MediaMetadata.METADATA_KEY_DURATION, st.durationMs.toLong())
        st.albumArt?.let { art ->
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
        }
        mediaSession.setMetadata(builder.build())
    }

    private fun updateMediaSessionState() {
        val st = MusicPlayerController.state.value
        val playbackStateCode = when {
            st.isPreparing -> PlaybackState.STATE_BUFFERING
            st.isPlaying -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val currentPos = runCatching { mediaPlayer?.currentPosition }.getOrNull()
            ?: MusicPlayerController.positionMs.value
        val pbState = PlaybackState.Builder()
            .setActions(actions)
            .setState(playbackStateCode, currentPos.toLong(), if (st.isPlaying) st.playbackSpeed else 0f)
            .build()
        mediaSession.setPlaybackState(pbState)
    }

    private fun enterForegroundWithNotification() {
        val notif = buildMediaNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIF_MUSIC_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIF_MUSIC_ID, notif)
        }
    }

    private fun updateNotification() {
        if (!MusicPlayerController.state.value.hasActiveTrack) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIF_MUSIC_ID, buildMediaNotification())
    }

    private fun buildMediaNotification(): Notification {
        val st = MusicPlayerController.state.value

        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val prevPending = servicePendingIntent(11, ACTION_PREVIOUS)
        val togglePending = servicePendingIntent(12, ACTION_TOGGLE_PLAY_PAUSE)
        val nextPending = servicePendingIntent(13, ACTION_NEXT)
        val stopPending = servicePendingIntent(14, ACTION_STOP)

        val playPauseIcon = if (st.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val playPauseLabel = if (st.isPlaying) "Tạm dừng" else "Phát"

        val builder = Notification.Builder(this, DownloadAllApp.CHANNEL_MUSIC)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(st.title.ifBlank { "Đang phát nhạc" })
            .setContentText(st.artist.ifBlank { "Download All" })
            .setContentIntent(openAppIntent)
            .setDeleteIntent(stopPending)
            .setOngoing(st.isPlaying)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_previous, "Trước", prevPending).build())
            .addAction(Notification.Action.Builder(playPauseIcon, playPauseLabel, togglePending).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_next, "Tiếp", nextPending).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Đóng", stopPending).build())
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )

        st.albumArt?.let { builder.setLargeIcon(it) }
        return builder.build()
    }

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, MusicPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private data class ExtractedAudioMeta(
        val title: String?,
        val artist: String?,
        val albumArt: Bitmap?
    )

    private fun extractAudioMetadata(item: DownloadedMediaItem): ExtractedAudioMeta {
        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var artBitmap: Bitmap? = null

        try {
            retriever.setDataSource(applicationContext, item.uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            val artBytes = retriever.embeddedPicture
            if (artBytes != null) {
                artBitmap = decodeSampledBitmap(artBytes, 640)
            }
        } catch (_: Throwable) {
            // Fall through to cached / YouTube thumbnail fallback
        } finally {
            runCatching { retriever.release() }
        }

        // Fallback: resolve & cache YouTube thumbnail from `[VIDEO_ID]` in filename so Music Player has rich artwork!
        if (artBitmap == null) {
            artBitmap = resolveOrFetchThumbnailFromName(item.displayName)
        }

        return ExtractedAudioMeta(title, artist, artBitmap)
    }

    private fun resolveOrFetchThumbnailFromName(displayName: String): Bitmap? = runCatching {
        val idMatch = Regex("""\[([a-zA-Z0-9_-]{11})]""").find(displayName) ?: return null
        val videoId = idMatch.groupValues[1]
        val thumbDir = File(filesDir, "track_thumbs").apply { mkdirs() }
        val cacheFile = File(thumbDir, "$videoId.jpg")

        if (cacheFile.exists() && cacheFile.length() > 1024) {
            return decodeSampledBitmap(cacheFile.readBytes(), 640)
        }

        val urls = listOf(
            "https://i.ytimg.com/vi/$videoId/sddefault.jpg",
            "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        )
        for (url in urls) {
            val bytes = runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 6_000
                    readTimeout = 8_000
                }
                val ok = conn.responseCode in 200..299
                val data = if (ok) conn.inputStream.use { it.readBytes() } else null
                conn.disconnect()
                data
            }.getOrNull()

            if (bytes != null && bytes.size > 2048) {
                runCatching { cacheFile.writeBytes(bytes) }
                return decodeSampledBitmap(bytes, 640)
            }
        }
        null
    }.getOrNull()

    private fun decodeSampledBitmap(bytes: ByteArray, maxWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxWidth) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun applyHiFiAudioEffects(enabled: Boolean) {
        releaseAudioEffects()
        if (!enabled) return
        val sessionId = runCatching { mediaPlayer?.audioSessionId ?: 0 }.getOrDefault(0)
        if (sessionId <= 0) return

        runCatching {
            bassBoost = BassBoost(0, sessionId).apply {
                if (strengthSupported) {
                    setStrength(450.toShort())
                }
                this.enabled = true
            }
        }
        runCatching {
            loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                setTargetGain(400) // +4dB subtle clarity & loudness lift for low-bitrate tracks
                this.enabled = true
            }
        }
    }

    private fun setAudioEffectsActive(active: Boolean) {
        runCatching { bassBoost?.enabled = active }
        runCatching { loudnessEnhancer?.enabled = active }
    }

    private fun releaseAudioEffects() {
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        bassBoost = null
        loudnessEnhancer = null
    }

    private fun releaseMediaPlayer() {
        stopProgressLoop()
        releaseAudioEffects()
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null
    }

    private fun stopAndCleanup() {
        sleepTimerJob?.cancel()
        metadataJob?.cancel()
        resolveJob?.cancel()
        prefetchJob?.cancel()
        releaseMediaPlayer()
        abandonAudioFocus()
        MusicPlayerController.reset()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (isNoisyReceiverRegistered) {
            runCatching { unregisterReceiver(noisyReceiver) }
            isNoisyReceiverRegistered = false
        }
        releaseMediaPlayer()
        abandonAudioFocus()
        runCatching {
            mediaSession.isActive = false
            mediaSession.release()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_MUSIC_ID = 2001
        private const val STREAM_CACHE_TTL_MS = 90L * 60L * 1000L

        const val ACTION_PLAY_QUEUE = "com.congdu.downloadall.music.PLAY_QUEUE"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.congdu.downloadall.music.TOGGLE"
        const val ACTION_PAUSE = "com.congdu.downloadall.music.PAUSE"
        const val ACTION_NEXT = "com.congdu.downloadall.music.NEXT"
        const val ACTION_PREVIOUS = "com.congdu.downloadall.music.PREVIOUS"
        const val ACTION_PLAY_INDEX = "com.congdu.downloadall.music.PLAY_INDEX"
        const val ACTION_SEEK_TO = "com.congdu.downloadall.music.SEEK_TO"
        const val ACTION_SEEK_BY = "com.congdu.downloadall.music.SEEK_BY"
        const val ACTION_TOGGLE_SHUFFLE = "com.congdu.downloadall.music.SHUFFLE"
        const val ACTION_TOGGLE_HIFI = "com.congdu.downloadall.music.HIFI"
        const val ACTION_CYCLE_REPEAT = "com.congdu.downloadall.music.REPEAT"
        const val ACTION_SET_SPEED = "com.congdu.downloadall.music.SPEED"
        const val ACTION_SET_SLEEP_TIMER = "com.congdu.downloadall.music.TIMER"
        const val ACTION_STOP = "com.congdu.downloadall.music.STOP"

        const val EXTRA_INDEX = "extra_index"
        const val EXTRA_POSITION_MS = "extra_position_ms"
        const val EXTRA_DELTA_MS = "extra_delta_ms"
        const val EXTRA_SPEED = "extra_speed"
        const val EXTRA_TIMER_MINUTES = "extra_timer_minutes"
    }
}
