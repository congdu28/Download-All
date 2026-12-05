package com.congdu.downloadall.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.congdu.downloadall.PipVideoBridge
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.data.LibraryThumbnailCache
import com.congdu.downloadall.data.SavedMediaKind
import com.congdu.downloadall.ui.theme.BrandBlue
import com.congdu.downloadall.ui.theme.BrandCyan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun InAppMediaPlayerOverlay(
    playlist: List<DownloadedMediaItem>,
    initialIndex: Int,
    onShare: (DownloadedMediaItem) -> Unit,
    onOpenExternal: (DownloadedMediaItem) -> Unit,
    onDismiss: () -> Unit
) {
    if (playlist.isEmpty()) {
        onDismiss()
        return
    }

    var currentIndex by remember(playlist, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, playlist.lastIndex))
    }
    val currentItem = playlist[currentIndex]
    val hasPrev = currentIndex > 0
    val hasNext = currentIndex < playlist.lastIndex

    key(currentItem.uri) {
        when (currentItem.kind) {
            SavedMediaKind.VIDEO -> VideoPlayerWithPipOverlay(
                item = currentItem,
                indexLabel = if (playlist.size > 1) "${currentIndex + 1}/${playlist.size}" else null,
                hasPrev = hasPrev,
                hasNext = hasNext,
                onPrev = { if (hasPrev) currentIndex-- },
                onNext = { if (hasNext) currentIndex++ },
                onShare = { onShare(currentItem) },
                onOpenExternal = { onOpenExternal(currentItem) },
                onClose = onDismiss
            )

            SavedMediaKind.IMAGE -> {
                BackHandler { onDismiss() }
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF05070D)) {
                    ImageViewerBody(
                        item = currentItem,
                        indexLabel = if (playlist.size > 1) "${currentIndex + 1}/${playlist.size}" else null,
                        hasPrev = hasPrev,
                        hasNext = hasNext,
                        onPrev = { if (hasPrev) currentIndex-- },
                        onNext = { if (hasNext) currentIndex++ },
                        onShare = { onShare(currentItem) },
                        onOpenExternal = { onOpenExternal(currentItem) },
                        onClose = onDismiss
                    )
                }
            }

            SavedMediaKind.AUDIO -> onDismiss()
        }
    }
}

/**
 * Hardware-accelerated TextureView + MediaPlayer Video Player supporting:
 * - Seamless Full-Screen <-> Draggable Floating In-App PiP transition without restarting playback!
 * - Custom Speed Slider (0.25x - 3.00x)
 * - Proper Android AudioFocus so external apps never overlap audio
 */
@Composable
private fun VideoPlayerWithPipOverlay(
    item: DownloadedMediaItem,
    indexLabel: String?,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var activeSurface by remember { mutableStateOf<Surface?>(null) }

    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var hiFiBoostEnabled by remember { mutableStateOf(true) }
    var bassBoost by remember { mutableStateOf<BassBoost?>(null) }
    var loudnessEnhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }

    val applyVideoHiFi: (MediaPlayer?, Boolean) -> Unit = { player, enabled ->
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        bassBoost = null
        loudnessEnhancer = null
        if (enabled && player != null) {
            val sessionId = runCatching { player.audioSessionId }.getOrDefault(0)
            if (sessionId > 0) {
                runCatching {
                    bassBoost = BassBoost(0, sessionId).apply {
                        if (strengthSupported) setStrength(450.toShort())
                        this.enabled = true
                    }
                }
                runCatching {
                    loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                        setTargetGain(400)
                        this.enabled = true
                    }
                }
            }
        }
    }

    val setVideoHiFiActive: (Boolean) -> Unit = { active ->
        runCatching { bassBoost?.enabled = active && hiFiBoostEnabled }
        runCatching { loudnessEnhancer?.enabled = active && hiFiBoostEnabled }
    }

    var isSeeking by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Floating in-app PiP & Android System PiP state
    var isPipMode by remember { mutableStateOf(false) }
    var pipOffsetX by remember { mutableFloatStateOf(0f) }
    var pipOffsetY by remember { mutableFloatStateOf(0f) }
    var hasExactMetadataRatio by remember { mutableStateOf(false) }
    var videoRotation by remember { mutableIntStateOf(0) }
    val isInSystemPip by PipVideoBridge.isInSystemPip.collectAsStateWithLifecycle()

    // Detect TRUE display aspect ratio (handling 90/270 degree rotation metadata on vertical TikTok/phone videos!)
    LaunchedEffect(item.uri) {
        val meta = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, item.uri)
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (w > 0 && h > 0) {
                    val displayW = if (rot == 90 || rot == 270) h else w
                    val displayH = if (rot == 90 || rot == 270) w else h
                    rot to (displayW.toFloat() / displayH.toFloat()).coerceIn(0.45f, 2.35f)
                } else null
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
        if (meta != null) {
            videoRotation = meta.first
            videoAspectRatio = meta.second
            hasExactMetadataRatio = true
            PipVideoBridge.updateVideoState(active = true, widthRatio = meta.second)
        }
    }

    // Sync active video state & aspect ratio with MainActivity for System PiP
    LaunchedEffect(videoAspectRatio) {
        PipVideoBridge.updateVideoState(active = true, widthRatio = videoAspectRatio)
    }

    DisposableEffect(Unit) {
        onDispose {
            PipVideoBridge.updateVideoState(active = false)
        }
    }

    // Pressing system Back in full-screen minimizes to floating in-app PiP (user can dismiss anytime with X)
    BackHandler(enabled = !isPipMode && !isInSystemPip) {
        isPipMode = true
    }

    // Create & manage MediaPlayer + AudioFocus cleanly across Full-Screen and PiP transitions
    DisposableEffect(item.uri) {
        val am = context.getSystemService(AudioManager::class.java)
        val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    runCatching {
                        if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
                    }
                    setVideoHiFiActive(false)
                    isPlaying = false
                }
            }
            .build()
        runCatching { am?.requestAudioFocus(focusReq) }

        val mp = MediaPlayer()
        mediaPlayer = mp

        // Register direct synchronous lifecycle hooks so tapping X on System PiP stops audio IMMEDIATELY
        val stopAndCloseHook: () -> Unit = {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { am?.abandonAudioFocusRequest(focusReq) }
            isPlaying = false
            onClose()
        }
        val pauseHook: () -> Unit = {
            runCatching {
                if (mp.isPlaying) mp.pause()
            }
            setVideoHiFiActive(false)
            isPlaying = false
        }
        PipVideoBridge.onStopAndCloseVideo = stopAndCloseHook
        PipVideoBridge.onPauseVideo = pauseHook

        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            mp.setDataSource(context, item.uri)
            mp.setOnVideoSizeChangedListener { _, w, h ->
                // Do NOT overwrite MediaMetadataRetriever's rotation-aware display aspect ratio!
                if (!hasExactMetadataRatio && w > 0 && h > 0) {
                    val displayW = if (videoRotation == 90 || videoRotation == 270) h else w
                    val displayH = if (videoRotation == 90 || videoRotation == 270) w else h
                    videoAspectRatio = (displayW.toFloat() / displayH.toFloat()).coerceIn(0.45f, 2.35f)
                }
            }
            mp.setOnPreparedListener { player ->
                isPrepared = true
                durationMs = player.duration.coerceAtLeast(0)
                activeSurface?.let { runCatching { player.setSurface(it) } }
                applyVideoHiFi(player, hiFiBoostEnabled)
                player.start()
                isPlaying = true
            }
            mp.setOnCompletionListener {
                isPlaying = false
                setVideoHiFiActive(false)
                positionMs = durationMs
                showControls = true
            }
            mp.setOnErrorListener { _, _, _ ->
                errorText = "Không thể phát định dạng video này trong app. Bạn có thể mở bằng ứng dụng ngoài."
                isPrepared = true
                isPlaying = false
                showControls = true
                true
            }
            mp.prepareAsync()
        }.onFailure { err ->
            errorText = err.message ?: "Lỗi mở tệp video"
            isPrepared = true
        }

        onDispose {
            if (PipVideoBridge.onStopAndCloseVideo === stopAndCloseHook) {
                PipVideoBridge.onStopAndCloseVideo = null
            }
            if (PipVideoBridge.onPauseVideo === pauseHook) {
                PipVideoBridge.onPauseVideo = null
            }
            applyVideoHiFi(null, false)
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
            runCatching { activeSurface?.release() }
            runCatching { am?.abandonAudioFocusRequest(focusReq) }
            mediaPlayer = null
            activeSurface = null
        }
    }

    // Only poll MediaPlayer position while the scrubber UI is actually visible (0 recompositions during full-screen/PiP playback!)
    LaunchedEffect(isPlaying, isPrepared, isSeeking, showControls, isPipMode, isInSystemPip) {
        val controlsVisible = showControls && !isPipMode && !isInSystemPip
        if (controlsVisible && isPrepared && !isSeeking) {
            runCatching {
                mediaPlayer?.let { mp ->
                    positionMs = mp.currentPosition.coerceAtLeast(0)
                }
            }
        }
        while (controlsVisible && isPrepared && isPlaying && !isSeeking) {
            delay(500)
            runCatching {
                mediaPlayer?.let { mp ->
                    if (mp.isPlaying) {
                        positionMs = mp.currentPosition.coerceAtLeast(0)
                    }
                }
            }
        }
    }

    if (showSpeedDialog) {
        PlaybackSpeedSliderDialog(
            currentSpeed = playbackSpeed,
            accentColor = BrandCyan,
            onSpeedChanged = { newSpeed ->
                playbackSpeed = newSpeed
                runCatching {
                    mediaPlayer?.let { mp ->
                        val wasPlaying = mp.isPlaying
                        mp.playbackParams = mp.playbackParams.setSpeed(newSpeed)
                        if (!wasPlaying && mp.isPlaying) mp.pause()
                    }
                }
            },
            onDismiss = { showSpeedDialog = false }
        )
    }

    val togglePlayPause: () -> Unit = {
        val mp = mediaPlayer
        if (mp != null && isPrepared && errorText == null) {
            if (isPlaying) {
                runCatching { mp.pause() }
                setVideoHiFiActive(false)
                isPlaying = false
            } else {
                runCatching {
                    setVideoHiFiActive(true)
                    mp.start()
                    if (playbackSpeed != 1.0f) {
                        mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
                    }
                }
                isPlaying = true
            }
        }
    }

    // Shared TextureView composable that smoothly re-attaches surface across Full-Screen & PiP
    val videoSurface: @Composable (Modifier) -> Unit = { surfaceModifier ->
        AndroidView(
            modifier = surfaceModifier,
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var localSurface: Surface? = null

                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            val s = Surface(st)
                            localSurface = s
                            activeSurface = s
                            runCatching { mediaPlayer?.setSurface(s) }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            val s = localSurface
                            if (s != null && activeSurface === s) {
                                runCatching { mediaPlayer?.setSurface(null) }
                                activeSurface = null
                            }
                            runCatching { s?.release() }
                            localSurface = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            }
        )
    }

    if (isPipMode && !isInSystemPip) {
        // Floating Draggable PiP Window — does NOT block interaction with the app behind it!
        Box(modifier = Modifier.fillMaxSize()) {
            val pipWidth = if (videoAspectRatio < 0.85f) 142.dp else 216.dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 14.dp, bottom = 92.dp)
                    .offset { IntOffset(pipOffsetX.roundToInt(), pipOffsetY.roundToInt()) }
                    .width(pipWidth)
                    .aspectRatio(videoAspectRatio.coerceIn(0.62f, 1.85f))
                    .shadow(16.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .border(1.5.dp, BrandCyan.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            pipOffsetX += dragAmount.x
                            pipOffsetY += dragAmount.y
                        }
                    }
                    .clickable {
                        isPipMode = false
                        showControls = true
                    }
            ) {
                videoSurface(Modifier.fillMaxSize())

                // Subtle top/bottom scrim for crisp PiP buttons
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.45f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f)
                                )
                            )
                        )
                )

                // Top-left Expand badge
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = "Phóng to",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Top-right Close (X) button so user can dismiss PiP anytime
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Tắt PiP",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Center Play/Pause button in PiP
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.7f))
                        .clickable(onClick = togglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) AppVectorIcons.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    } else {
        // Unified Full-Screen & Android System PiP Video Container:
        // Keeps the EXACT SAME TextureView & MediaPlayer mounted across Full-Screen <-> System PiP
        // so playback NEVER restarts or flickers, and strictly preserves portrait/landscape aspect ratio!
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    enabled = !isInSystemPip,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { showControls = !showControls }
        ) {
            val containerRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 9f / 16f
            val fitHeightFirst = containerRatio > videoAspectRatio
            val videoBoxModifier = if (fitHeightFirst) {
                Modifier
                    .align(Alignment.Center)
                    .fillMaxHeight()
                    .aspectRatio(ratio = videoAspectRatio, matchHeightConstraintsFirst = true)
            } else {
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .aspectRatio(ratio = videoAspectRatio, matchHeightConstraintsFirst = false)
            }
            Box(modifier = videoBoxModifier) {
                videoSurface(Modifier.fillMaxSize())
            }

            if (!isPrepared) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = BrandCyan
                )
            }

            if (!isInSystemPip) {
                errorText?.let { err ->
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(err, color = Color.White, textAlign = TextAlign.Center)
                        TextButton(onClick = onOpenExternal) {
                            Text("Mở bằng trình phát ngoài", color = BrandCyan, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = !isInSystemPip && showControls,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                val cleanVideoTitle = remember(item.displayName) {
                    LibraryThumbnailCache.cleanTrackTitle(item.displayName)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f))
                ) {
                    // 1. Clean Top Bar: Minimize PiP | Generous Full Title | Close
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable { isPipMode = true },
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = AppVectorIcons.ChevronDown,
                                    contentDescription = "Thu nhỏ PiP",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cleanVideoTitle,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!indexLabel.isNullOrBlank()) {
                                Text(
                                    text = "Video $indexLabel",
                                    color = Color.White.copy(alpha = 0.72f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onClose),
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Đóng hẳn",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // 2. Center Cinema Transport Controls (Prev | -10s | Play/Pause | +10s | Next)
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasPrev || hasNext) {
                            Surface(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = hasPrev, onClick = onPrev),
                                color = Color.Black.copy(alpha = 0.5f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        AppVectorIcons.SkipPrevious,
                                        contentDescription = "Video trước",
                                        tint = if (hasPrev) Color.White else Color.White.copy(alpha = 0.3f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val target = (positionMs - 10_000).coerceAtLeast(0)
                                    positionMs = target
                                    runCatching { mediaPlayer?.seekTo(target) }
                                },
                            color = Color.Black.copy(alpha = 0.55f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("-10s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .shadow(12.dp, CircleShape)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(BrandCyan, BrandBlue)))
                                .clickable(onClick = togglePlayPause),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) AppVectorIcons.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val target = (positionMs + 10_000).coerceAtMost(durationMs)
                                    positionMs = target
                                    runCatching { mediaPlayer?.seekTo(target) }
                                },
                            color = Color.Black.copy(alpha = 0.55f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("+10s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }

                        if (hasPrev || hasNext) {
                            Surface(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = hasNext, onClick = onNext),
                                color = Color.Black.copy(alpha = 0.5f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        AppVectorIcons.SkipNext,
                                        contentDescription = "Video tiếp",
                                        tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.3f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 3. Sleek Bottom Scrubber + Clean 4-Tool Action Dock
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Inline Time — Slider — Duration
                        val safeDuration = durationMs.coerceAtLeast(1)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = formatTimeMs(positionMs),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Slider(
                                value = positionMs.coerceIn(0, safeDuration).toFloat(),
                                onValueChange = {
                                    isSeeking = true
                                    positionMs = it.toInt()
                                },
                                onValueChangeFinished = {
                                    runCatching { mediaPlayer?.seekTo(positionMs) }
                                    isSeeking = false
                                },
                                valueRange = 0f..safeDuration.toFloat(),
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = BrandCyan,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                                )
                            )
                            Text(
                                text = formatTimeMs(durationMs),
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 12.sp
                            )
                        }

                        // Frosted Utility Bar: Hi-Fi | Speed | PiP | Share | Open External
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.10f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VideoActionPill(
                                    icon = AppVectorIcons.Equalizer,
                                    label = if (hiFiBoostEnabled) "Hi-Fi" else "Hi-Fi Tắt",
                                    active = hiFiBoostEnabled,
                                    onClick = {
                                        hiFiBoostEnabled = !hiFiBoostEnabled
                                        applyVideoHiFi(mediaPlayer, hiFiBoostEnabled)
                                    }
                                )
                                VideoActionPill(
                                    icon = AppVectorIcons.Speed,
                                    label = formatSpeedLabel(playbackSpeed),
                                    active = playbackSpeed != 1.0f,
                                    onClick = { showSpeedDialog = true }
                                )
                                VideoActionPill(
                                    icon = AppVectorIcons.ChevronDown,
                                    label = "PiP",
                                    active = false,
                                    onClick = { isPipMode = true }
                                )
                                VideoActionPill(
                                    icon = Icons.Default.Share,
                                    label = "Chia sẻ",
                                    active = false,
                                    onClick = onShare
                                )
                                VideoActionPill(
                                    icon = AppVectorIcons.OpenExternal,
                                    label = "Mở ngoài",
                                    active = false,
                                    onClick = onOpenExternal
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) BrandCyan else Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = if (active) BrandCyan else Color.White.copy(alpha = 0.8f),
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun PlayerTopBar(
    title: String,
    subtitle: String?,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
        }
        IconButton(onClick = onShare) {
            Icon(Icons.Default.Share, contentDescription = "Chia sẻ", tint = Color.White)
        }
        IconButton(onClick = onOpenExternal) {
            Icon(AppVectorIcons.OpenExternal, contentDescription = "Mở app ngoài", tint = Color.White)
        }
    }
}

@Composable
private fun ImageViewerBody(
    item: DownloadedMediaItem,
    indexLabel: String?,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = item.uri) {
        value = loadFullBitmapFromUri(context, item.uri)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val imageBmp = remember(bitmap) { bitmap?.asImageBitmap() }
        if (imageBmp != null) {
            Image(
                bitmap = imageBmp,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            offset = if (newScale > 1f) {
                                offset + pan
                            } else {
                                Offset.Zero
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = BrandCyan
            )
        }

        PlayerTopBar(
            title = item.displayName,
            subtitle = indexLabel?.let { "Ảnh $it • Chụm ngón tay để phóng to" } ?: "Chụm ngón tay để phóng to",
            onClose = onClose,
            onShare = onShare,
            onOpenExternal = onOpenExternal,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        if (hasPrev || hasNext) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrev, enabled = hasPrev) {
                    Icon(
                        AppVectorIcons.SkipPrevious,
                        contentDescription = "Ảnh trước",
                        tint = if (hasPrev) Color.White else Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text(
                    text = indexLabel ?: "",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onNext, enabled = hasNext) {
                    Icon(
                        AppVectorIcons.SkipNext,
                        contentDescription = "Ảnh tiếp",
                        tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
        }
    }
}

private suspend fun loadFullBitmapFromUri(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }.getOrNull()
}

private fun formatTimeMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}
