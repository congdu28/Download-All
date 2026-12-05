package com.congdu.downloadall.ui

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.congdu.downloadall.data.ResolvedPreviewStream
import com.congdu.downloadall.data.StreamPreviewResolver
import com.congdu.downloadall.service.MusicPlayerController
import com.congdu.downloadall.ui.theme.BrandBlue
import com.congdu.downloadall.ui.theme.BrandCyan
import com.congdu.downloadall.ui.theme.BrandPink
import com.congdu.downloadall.ui.theme.BrandViolet
import kotlinx.coroutines.delay

/**
 * Instant online Video / Audio preview modal dialog so the user can watch or listen
 * directly to a pasted link before downloading it!
 */
@Composable
fun OnlineStreamPreviewDialog(
    sourceUrl: String,
    sourceLabel: String,
    title: String?,
    thumbnail: Bitmap?,
    preferAudio: Boolean,
    onBackToSearch: (() -> Unit)? = null,
    onDownloadNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isResolving by remember { mutableStateOf(true) }
    var resolvedStream by remember { mutableStateOf<ResolvedPreviewStream?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var activeSurface by remember { mutableStateOf<Surface?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var isSeeking by remember { mutableStateOf(false) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
    var hiFiEnabled by remember { mutableStateOf(true) }
    var bassBoost by remember { mutableStateOf<BassBoost?>(null) }
    var loudnessEnhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }

    val applyHiFi: (MediaPlayer?, Boolean) -> Unit = { player, enabled ->
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        bassBoost = null
        loudnessEnhancer = null
        if (enabled && player != null) {
            val sid = runCatching { player.audioSessionId }.getOrDefault(0)
            if (sid > 0) {
                runCatching {
                    bassBoost = BassBoost(0, sid).apply {
                        if (strengthSupported) setStrength(450.toShort())
                        this.enabled = true
                    }
                }
                runCatching {
                    loudnessEnhancer = LoudnessEnhancer(sid).apply {
                        setTargetGain(400)
                        this.enabled = true
                    }
                }
            }
        }
    }

    val setHiFiActive: (Boolean) -> Unit = { active ->
        runCatching { bassBoost?.enabled = active && hiFiEnabled }
        runCatching { loudnessEnhancer?.enabled = active && hiFiEnabled }
    }
    val thumbImage = remember(thumbnail) { thumbnail?.asImageBitmap() }

    // Pause any local music cleanly before preview starts
    LaunchedEffect(Unit) {
        MusicPlayerController.pauseIfPlaying(context)
    }

    // Resolve stream URL asynchronously
    LaunchedEffect(sourceUrl, preferAudio) {
        isResolving = true
        errorMessage = null
        resolvedStream = null
        StreamPreviewResolver.resolve(context, sourceUrl, preferAudio)
            .onSuccess { stream ->
                resolvedStream = stream
                isResolving = false
            }
            .onFailure { err ->
                errorMessage = err.message ?: "Không thể phát xem trước liên kết này"
                isResolving = false
            }
    }

    // Manage streaming MediaPlayer + AudioFocus
    DisposableEffect(resolvedStream?.streamUrl) {
        val stream = resolvedStream
        if (stream == null) {
            onDispose { }
        } else {
            val am = context.getSystemService(AudioManager::class.java)
            val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(if (stream.isAudioOnly) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                .setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        runCatching { if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause() }
                        setHiFiActive(false)
                        isPlaying = false
                    }
                }
                .build()
            runCatching { am?.requestAudioFocus(focusReq) }

            val mp = MediaPlayer()
            mediaPlayer = mp
            isPrepared = false
            isPlaying = false
            durationMs = 0
            positionMs = 0

            runCatching {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(if (stream.isAudioOnly) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                mp.setDataSource(context, Uri.parse(stream.streamUrl), stream.headers)
                mp.setOnVideoSizeChangedListener { _, w, h ->
                    if (w > 0 && h > 0) {
                        videoAspectRatio = (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.35f)
                    }
                }
                mp.setOnPreparedListener { player ->
                    isPrepared = true
                    durationMs = player.duration.coerceAtLeast(0)
                    if (!stream.isAudioOnly) {
                        activeSurface?.let { runCatching { player.setSurface(it) } }
                    }
                    applyHiFi(player, hiFiEnabled)
                    player.start()
                    isPlaying = true
                }
                mp.setOnCompletionListener {
                    isPlaying = false
                    setHiFiActive(false)
                    positionMs = durationMs
                }
                mp.setOnErrorListener { _, _, _ ->
                    errorMessage = "Không thể phát trực tuyến định dạng này. Bạn vẫn có thể bấm Tải xuống ngay để xem offline."
                    isPrepared = true
                    isPlaying = false
                    true
                }
                mp.prepareAsync()
            }.onFailure { err ->
                errorMessage = err.message ?: "Lỗi kết nối luồng xem trước"
                isPrepared = true
            }

            onDispose {
                applyHiFi(null, false)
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
    }

    LaunchedEffect(isPrepared, isPlaying, isSeeking) {
        while (isPrepared && isPlaying && !isSeeking) {
            runCatching {
                mediaPlayer?.let { mp ->
                    if (mp.isPlaying) {
                        positionMs = mp.currentPosition.coerceAtLeast(0)
                    }
                }
            }
            delay(500)
        }
    }

    val accent = if (preferAudio) BrandPink else BrandCyan
    val displayTitle = resolvedStream?.title ?: title ?: "Xem trước từ $sourceLabel"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (preferAudio) "Nghe thử • $sourceLabel" else "Xem trước • $sourceLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                // Media Viewport (Video TextureView OR Audio Artwork Card)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (preferAudio) 176.dp else 250.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0A0F1E)),
                    contentAlignment = Alignment.Center
                ) {
                    val stream = resolvedStream
                    when {
                        isResolving -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = accent, strokeWidth = 3.dp)
                                Text(
                                    text = "Đang lấy luồng phát xem trước...",
                                    color = Color.White.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        errorMessage != null -> {
                            Text(
                                text = errorMessage!!,
                                color = Color(0xFFFCA5A5),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(16.dp)
                            )
                        }

                        stream != null && stream.isAudioOnly -> {
                            // Sleek Audio Preview Artwork Card
                            if (thumbImage != null) {
                                Image(
                                    bitmap = thumbImage,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alpha = 0.32f,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(86.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Brush.linearGradient(listOf(BrandViolet, BrandPink))),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (thumbImage != null) {
                                        Image(
                                            bitmap = thumbImage,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = AppVectorIcons.Music,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(38.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (!isPrepared) "Đang đệm âm thanh..." else if (isPlaying) "Đang phát nghe thử" else "Đã tạm dừng",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        stream != null -> {
                            // Live Video Stream TextureView (keeps exact portrait/landscape aspect ratio!)
                            BoxWithConstraints(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                val boxRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 16f / 9f
                                val fitHeight = boxRatio > videoAspectRatio
                                val surfaceModifier = if (fitHeight) {
                                    Modifier
                                        .fillMaxHeight()
                                        .aspectRatio(videoAspectRatio, matchHeightConstraintsFirst = true)
                                } else {
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(videoAspectRatio, matchHeightConstraintsFirst = false)
                                }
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
                            if (!isPrepared) {
                                CircularProgressIndicator(color = accent, strokeWidth = 3.dp)
                            }
                        }
                    }
                }

                // Playback Controls (shown once stream is resolved without error)
                if (resolvedStream != null && errorMessage == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val safeDur = durationMs.coerceAtLeast(1)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatPreviewTime(positionMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = positionMs.coerceIn(0, safeDur).toFloat(),
                                onValueChange = {
                                    isSeeking = true
                                    positionMs = it.toInt()
                                },
                                onValueChangeFinished = {
                                    runCatching { mediaPlayer?.seekTo(positionMs) }
                                    isSeeking = false
                                },
                                valueRange = 0f..safeDur.toFloat(),
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent
                                )
                            )
                            Text(
                                text = formatPreviewTime(durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                enabled = isPrepared,
                                onClick = {
                                    val t = (positionMs - 10_000).coerceAtLeast(0)
                                    positionMs = t
                                    runCatching { mediaPlayer?.seekTo(t) }
                                }
                            ) {
                                Text("-10s", fontWeight = FontWeight.Bold)
                            }

                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            if (preferAudio) listOf(BrandViolet, BrandPink) else listOf(BrandCyan, BrandBlue)
                                        )
                                    )
                                    .clickable(enabled = isPrepared) {
                                        val mp = mediaPlayer ?: return@clickable
                                        if (isPlaying) {
                                            runCatching { mp.pause() }
                                            setHiFiActive(false)
                                            isPlaying = false
                                        } else {
                                            runCatching {
                                                setHiFiActive(true)
                                                mp.start()
                                            }
                                            isPlaying = true
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) AppVectorIcons.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            TextButton(
                                enabled = isPrepared,
                                onClick = {
                                    val t = (positionMs + 10_000).coerceAtMost(durationMs)
                                    positionMs = t
                                    runCatching { mediaPlayer?.seekTo(t) }
                                }
                            ) {
                                Text("+10s", fontWeight = FontWeight.Bold)
                            }

                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        1.dp,
                                        if (hiFiEnabled) accent else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        hiFiEnabled = !hiFiEnabled
                                        applyHiFi(mediaPlayer, hiFiEnabled)
                                    },
                                color = if (hiFiEnabled) accent.copy(alpha = 0.16f) else Color.Transparent
                            ) {
                                Text(
                                    text = if (hiFiEnabled) "Hi-Fi ON" else "Hi-Fi",
                                    color = if (hiFiEnabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom Action Row: Back to Search (or Close) | Download Now!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBackToSearch != null) {
                        TextButton(
                            onClick = onBackToSearch,
                            modifier = Modifier.weight(0.95f)
                        ) {
                            Text("← Chọn bài khác", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    } else {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(0.8f)
                        ) {
                            Text("Đóng", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.4f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(
                                Brush.horizontalGradient(
                                    if (preferAudio) listOf(BrandViolet, BrandPink) else listOf(BrandCyan, BrandBlue)
                                )
                            )
                            .clickable {
                                onDismiss()
                                onDownloadNow()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = AppVectorIcons.Download,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (preferAudio) "Tải Nhạc ngay" else "Tải Video ngay",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatPreviewTime(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(totalSec / 60, totalSec % 60)
}
