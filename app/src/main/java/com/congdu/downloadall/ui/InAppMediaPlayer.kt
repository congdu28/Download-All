package com.congdu.downloadall.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.data.SavedMediaKind
import com.congdu.downloadall.ui.theme.BrandBlue
import com.congdu.downloadall.ui.theme.BrandCyan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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

    BackHandler { onDismiss() }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF05070D)
    ) {
        key(currentItem.uri) {
            when (currentItem.kind) {
                SavedMediaKind.VIDEO -> VideoPlayerBody(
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

                SavedMediaKind.IMAGE -> ImageViewerBody(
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

                SavedMediaKind.AUDIO -> onDismiss()
            }
        }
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
private fun VideoPlayerBody(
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
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var isSeeking by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Request AudioFocus for Video so opening another app pauses Video cleanly too
    DisposableEffect(Unit) {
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
                    runCatching { videoViewRef?.pause() }
                    isPlaying = false
                }
            }
            .build()
        runCatching { am?.requestAudioFocus(focusReq) }

        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            runCatching { am?.abandonAudioFocusRequest(focusReq) }
            videoViewRef = null
        }
    }

    LaunchedEffect(isPlaying, isPrepared, isSeeking) {
        while (isPrepared && isPlaying && !isSeeking) {
            runCatching {
                val vv = videoViewRef
                if (vv != null) {
                    positionMs = vv.currentPosition.coerceAtLeast(0)
                }
            }
            delay(250)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { showControls = !showControls }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    val vv = VideoView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            Gravity.CENTER
                        )
                        setVideoURI(item.uri)
                        setOnPreparedListener { mp ->
                            isPrepared = true
                            durationMs = mp.duration.coerceAtLeast(0)
                            start()
                            isPlaying = true
                        }
                        setOnCompletionListener {
                            isPlaying = false
                            positionMs = durationMs
                            showControls = true
                        }
                        setOnErrorListener { _, _, _ ->
                            errorText = "Không thể phát định dạng video này trong app. Bạn có thể bấm góc trên để mở bằng ứng dụng ngoài."
                            isPrepared = true
                            isPlaying = false
                            showControls = true
                            true
                        }
                    }
                    videoViewRef = vv
                    addView(vv)
                }
            }
        )

        if (!isPrepared) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = BrandCyan
            )
        }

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

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PlayerTopBar(
                    title = item.displayName,
                    subtitle = indexLabel?.let { "Video $it" } ?: "Trình phát Video",
                    onClose = onClose,
                    onShare = onShare,
                    onOpenExternal = onOpenExternal,
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                // Bottom Controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val safeDuration = durationMs.coerceAtLeast(1)
                    Slider(
                        value = positionMs.coerceIn(0, safeDuration).toFloat(),
                        onValueChange = {
                            isSeeking = true
                            positionMs = it.toInt()
                        },
                        onValueChangeFinished = {
                            runCatching { videoViewRef?.seekTo(positionMs) }
                            isSeeking = false
                        },
                        valueRange = 0f..safeDuration.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = BrandCyan,
                            activeTrackColor = BrandCyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(formatTimeMs(positionMs), color = Color.White, fontSize = 12.sp)
                        Text(formatTimeMs(durationMs), color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onPrev, enabled = hasPrev) {
                            Icon(
                                AppVectorIcons.SkipPrevious,
                                contentDescription = "Video trước",
                                tint = if (hasPrev) Color.White else Color.White.copy(alpha = 0.3f),
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        TextButton(onClick = {
                            val target = (positionMs - 10_000).coerceAtLeast(0)
                            positionMs = target
                            runCatching { videoViewRef?.seekTo(target) }
                        }) {
                            Text("-10s", color = Color.White, fontWeight = FontWeight.Bold)
                        }

                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(BrandCyan, BrandBlue)))
                                .clickable {
                                    val vv = videoViewRef ?: return@clickable
                                    if (isPlaying) {
                                        runCatching { vv.pause() }
                                        isPlaying = false
                                    } else {
                                        runCatching { vv.start() }
                                        isPlaying = true
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) AppVectorIcons.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        TextButton(onClick = {
                            val target = (positionMs + 10_000).coerceAtMost(durationMs)
                            positionMs = target
                            runCatching { videoViewRef?.seekTo(target) }
                        }) {
                            Text("+10s", color = Color.White, fontWeight = FontWeight.Bold)
                        }

                        IconButton(onClick = onNext, enabled = hasNext) {
                            Icon(
                                AppVectorIcons.SkipNext,
                                contentDescription = "Video tiếp",
                                tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.3f),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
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
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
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
