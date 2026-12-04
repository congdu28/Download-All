package com.congdu.downloadall.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.service.MusicPlayerController
import com.congdu.downloadall.service.MusicPlayerState
import com.congdu.downloadall.service.RepeatMode
import com.congdu.downloadall.ui.theme.BrandBlue
import com.congdu.downloadall.ui.theme.BrandCyan
import com.congdu.downloadall.ui.theme.BrandEmerald
import com.congdu.downloadall.ui.theme.BrandPink
import com.congdu.downloadall.ui.theme.BrandViolet
import kotlinx.coroutines.isActive

/**
 * Persistent floating Mini Player docked above the bottom NavigationBar whenever music is active.
 */
@Composable
fun MusicMiniPlayerBar(
    state: MusicPlayerState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onExpand),
        color = Color(0xFF1A1433),
        tonalElevation = 6.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = BrandPink,
                trackColor = Color.White.copy(alpha = 0.14f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Miniature album art
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(BrandViolet, BrandPink))),
                    contentAlignment = Alignment.Center
                ) {
                    val art = state.albumArt
                    if (art != null) {
                        Image(
                            bitmap = art.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = AppVectorIcons.Music,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title.ifBlank { "Đang phát nhạc" },
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        text = state.artist.ifBlank { "Download All" },
                        color = Color.White.copy(alpha = 0.68f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = if (state.isPlaying) AppVectorIcons.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "Tạm dừng" else "Phát",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppVectorIcons.SkipNext,
                        contentDescription = "Bài tiếp",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Tắt nhạc",
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Full-screen Real Music Player with rotating vinyl disc, embedded album art, Audio Focus,
 * Shuffle, 3-state Repeat, Playback Speed, Sleep Timer, and Playlist Queue!
 */
@Composable
fun FullMusicPlayerOverlay(
    state: MusicPlayerState,
    onMinimize: () -> Unit,
    onShare: (DownloadedMediaItem) -> Unit,
    onOpenExternal: (DownloadedMediaItem) -> Unit
) {
    val context = LocalContext.current
    val currentItem = state.currentItem
    if (currentItem == null) {
        onMinimize()
        return
    }

    var isSeeking by remember { mutableStateOf(false) }
    var sliderPos by remember { mutableIntStateOf(state.positionMs) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    var showQueueDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.positionMs, isSeeking) {
        if (!isSeeking) {
            sliderPos = state.positionMs
        }
    }

    // Smooth continuous vinyl rotation that pauses cleanly at current angle
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(state.isPlaying) {
        while (state.isPlaying && isActive) {
            val start = rotation.value % 360f
            rotation.snapTo(start)
            rotation.animateTo(
                targetValue = start + 360f,
                animationSpec = tween(durationMillis = 18_000, easing = LinearEasing)
            )
        }
    }

    BackHandler { onMinimize() }

    // Speed Picker Dialog
    if (showSpeedDialog) {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text("Tốc độ phát nhạc", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    speeds.forEach { spd ->
                        val selected = kotlin.math.abs(state.playbackSpeed - spd) < 0.01f
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    MusicPlayerController.setPlaybackSpeed(context, spd)
                                    showSpeedDialog = false
                                },
                            color = if (selected) BrandViolet.copy(alpha = 0.22f) else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (spd == 1.0f) "1.0x (Bình thường)" else "${spd}x",
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) BrandViolet else MaterialTheme.colorScheme.onSurface
                                )
                                if (selected) {
                                    Text("✓", color = BrandViolet, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialog = false }) { Text("Đóng") }
            }
        )
    }

    // Sleep Timer Dialog
    if (showTimerDialog) {
        val options = listOf(0 to "Tắt hẹn giờ", 10 to "10 phút", 15 to "15 phút", 30 to "30 phút", 60 to "60 phút")
        AlertDialog(
            onDismissRequest = { showTimerDialog = false },
            title = { Text("Hẹn giờ tắt nhạc", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.forEach { (mins, label) ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    MusicPlayerController.setSleepTimerMinutes(context, mins)
                                    showTimerDialog = false
                                },
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        ) {
                            Text(
                                text = label,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTimerDialog = false }) { Text("Đóng") }
            }
        )
    }

    // Queue / Playlist Dialog
    if (showQueueDialog) {
        AlertDialog(
            onDismissRequest = { showQueueDialog = false },
            title = { Text("Danh sách phát (${state.playlist.size} bài)", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    itemsIndexed(state.playlist, key = { _, it -> it.uri.toString() }) { idx, track ->
                        val isCurrent = idx == state.currentIndex
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    MusicPlayerController.playAtIndex(context, idx)
                                    showQueueDialog = false
                                },
                            color = if (isCurrent) BrandViolet.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isCurrent) "▶" else "${idx + 1}",
                                    color = if (isCurrent) BrandPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.displayName.substringBeforeLast('.'),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) BrandPink else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = Formatter.formatShortFileSize(context, track.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQueueDialog = false }) { Text("Đóng") }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF231144), Color(0xFF121629), Color(0xFF070911))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Top Bar (Minimize to Mini Player, Counter, Share, Open External)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onMinimize) {
                    Icon(
                        imageVector = AppVectorIcons.ChevronDown,
                        contentDescription = "Thu nhỏ",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "ĐANG PHÁT NHẠC",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "Bài ${state.currentIndex + 1} / ${state.playlist.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(onClick = { onShare(currentItem) }) {
                    Icon(Icons.Default.Share, contentDescription = "Chia sẻ", tint = Color.White)
                }
                IconButton(onClick = { onOpenExternal(currentItem) }) {
                    Icon(AppVectorIcons.OpenExternal, contentDescription = "Mở app ngoài", tint = Color.White)
                }
            }

            // 2. Rotating Vinyl / Album Artwork Disc
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .graphicsLayer { rotationZ = rotation.value }
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xFF2E1065), Color(0xFF0F172A), Color(0xFF020617))
                        )
                    )
                    .border(3.dp, Brush.linearGradient(listOf(BrandCyan, BrandViolet, BrandPink)), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                val art = state.albumArt
                if (art != null) {
                    Image(
                        bitmap = art.asImageBitmap(),
                        contentDescription = "Ảnh bìa",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(164.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(BrandViolet, BrandPink, BrandBlue))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppVectorIcons.Music,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(64.dp)
                        )
                    }
                }
                // Vinyl spindle center dot
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0B0E18))
                        .border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                )
            }

            // 3. Track Title, Artist & Active Status Chips
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = state.title.ifBlank { currentItem.displayName.substringBeforeLast('.') },
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee()
                )
                Text(
                    text = "${state.artist} • ${Formatter.formatShortFileSize(context, currentItem.sizeBytes)}",
                    color = Color.White.copy(alpha = 0.68f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Active Speed / Sleep Timer Badges
                if (state.playbackSpeed != 1.0f || state.sleepTimerRemainingSec > 0L) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.playbackSpeed != 1.0f) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BrandCyan.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "Tốc độ ${state.playbackSpeed}x",
                                    color = BrandCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (state.sleepTimerRemainingSec > 0L) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BrandEmerald.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "Tắt sau ${formatSeconds(state.sleepTimerRemainingSec)}",
                                    color = BrandEmerald,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            // 4. Seekbar + Main Controls + Pro Tool Bar
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val safeDuration = state.durationMs.coerceAtLeast(1)
                Slider(
                    value = sliderPos.coerceIn(0, safeDuration).toFloat(),
                    onValueChange = {
                        isSeeking = true
                        sliderPos = it.toInt()
                    },
                    onValueChangeFinished = {
                        MusicPlayerController.seekTo(context, sliderPos)
                        isSeeking = false
                    },
                    valueRange = 0f..safeDuration.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = BrandPink,
                        activeTrackColor = BrandViolet,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatMillis(sliderPos), color = Color.White, fontSize = 12.sp)
                    Text(formatMillis(state.durationMs), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                }

                // Main Transport Row: Shuffle | Prev | Play/Pause | Next | Repeat
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { MusicPlayerController.toggleShuffle(context) }) {
                        Icon(
                            imageVector = AppVectorIcons.Shuffle,
                            contentDescription = "Ngẫu nhiên",
                            tint = if (state.shuffleEnabled) BrandCyan else Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(onClick = { MusicPlayerController.previous(context) }) {
                        Icon(
                            imageVector = AppVectorIcons.SkipPrevious,
                            contentDescription = "Bài trước",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(BrandViolet, BrandPink)))
                            .clickable { MusicPlayerController.togglePlayPause(context) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isPreparing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = Color.White,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) AppVectorIcons.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (state.isPlaying) "Tạm dừng" else "Phát",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    IconButton(onClick = { MusicPlayerController.next(context) }) {
                        Icon(
                            imageVector = AppVectorIcons.SkipNext,
                            contentDescription = "Bài tiếp",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Box(contentAlignment = Alignment.Center) {
                        IconButton(onClick = { MusicPlayerController.cycleRepeatMode(context) }) {
                            Icon(
                                imageVector = AppVectorIcons.Repeat,
                                contentDescription = "Lặp lại",
                                tint = if (state.repeatMode != RepeatMode.OFF) BrandPink else Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (state.repeatMode == RepeatMode.ONE) {
                            Text(
                                text = "1",
                                color = BrandPink,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 6.dp, end = 6.dp)
                            )
                        }
                    }
                }

                // Pro Toolbar: -10s | Speed | Timer | Queue | +10s
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White.copy(alpha = 0.08f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { MusicPlayerController.seekBy(context, -10_000) }) {
                            Text("-10s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        PlayerToolPill(
                            icon = AppVectorIcons.Speed,
                            label = "${state.playbackSpeed}x",
                            active = state.playbackSpeed != 1.0f,
                            onClick = { showSpeedDialog = true }
                        )

                        PlayerToolPill(
                            icon = AppVectorIcons.Timer,
                            label = if (state.sleepTimerRemainingSec > 0L) formatSeconds(state.sleepTimerRemainingSec) else "Hẹn giờ",
                            active = state.sleepTimerRemainingSec > 0L,
                            onClick = { showTimerDialog = true }
                        )

                        PlayerToolPill(
                            icon = AppVectorIcons.QueueMusic,
                            label = "Danh sách",
                            active = false,
                            onClick = { showQueueDialog = true }
                        )

                        TextButton(onClick = { MusicPlayerController.seekBy(context, 10_000) }) {
                            Text("+10s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerToolPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) BrandCyan else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = if (active) BrandCyan else Color.White.copy(alpha = 0.78f),
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
        )
    }
}

private fun formatMillis(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}

private fun formatSeconds(secTotal: Long): String {
    val min = secTotal / 60
    val sec = secTotal % 60
    return "%02d:%02d".format(min, sec)
}
