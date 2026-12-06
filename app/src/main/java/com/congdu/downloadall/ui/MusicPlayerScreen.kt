package com.congdu.downloadall.ui

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import com.congdu.downloadall.data.AppPreferences
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.data.LibraryThumbnailCache
import com.congdu.downloadall.data.LyricsFetcher
import com.congdu.downloadall.data.LyricsResult
import com.congdu.downloadall.service.MusicPlayerController
import com.congdu.downloadall.service.MusicPlayerState
import com.congdu.downloadall.service.RepeatMode
import com.congdu.downloadall.ui.theme.BrandBlue
import com.congdu.downloadall.ui.theme.BrandCyan
import com.congdu.downloadall.ui.theme.BrandEmerald
import com.congdu.downloadall.ui.theme.BrandPink
import com.congdu.downloadall.ui.theme.BrandViolet
import kotlin.math.roundToInt

/**
 * Polished, jitter-free playback speed picker (0.25x -> 3.00x, step 0.05x) with fixed-width
 * hero readout, +/- fine-tune buttons, smooth slider, and symmetric 2x4 preset grid.
 * Shared by both Music Player and Video Player!
 */
@Composable
fun PlaybackSpeedSliderDialog(
    currentSpeed: Float,
    accentColor: Color,
    onSpeedChanged: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    var sliderVal by remember(currentSpeed) { mutableFloatStateOf(currentSpeed.coerceIn(0.25f, 3.0f)) }
    val presetRows = remember {
        listOf(
            listOf(0.5f, 0.75f, 1.0f, 1.25f),
            listOf(1.5f, 1.75f, 2.0f, 2.5f)
        )
    }

    val applySpeed: (Float) -> Unit = { raw ->
        val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(0.25f, 3.0f)
        sliderVal = snapped
        onSpeedChanged(snapped)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Tốc độ phát",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Kéo thanh trượt hoặc chọn mức có sẵn",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Centered Hero Readout with -0.05x / +0.05x fine-tune controls (fixed width, zero jitter!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { applySpeed(sliderVal - 0.05f) },
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "−",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Spacer(Modifier.width(16.dp))

                    Surface(
                        modifier = Modifier.width(124.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = accentColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2fx", sliderVal),
                            color = accentColor,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    Spacer(Modifier.width(16.dp))

                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable { applySpeed(sliderVal + 0.05f) },
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "+",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Smooth Slider + Scale Markers
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Slider(
                        value = sliderVal,
                        onValueChange = { raw -> applySpeed(raw) },
                        valueRange = 0.25f..3.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("0.25x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("1.00x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("3.00x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // Symmetric 2x4 Equal-Width Preset Grid (ZERO line wrapping, ZERO layout shift!)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presetRows.forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                val isSelected = kotlin.math.abs(sliderVal - preset) < 0.02f
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) accentColor else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(11.dp)
                                        )
                                        .clickable { applySpeed(preset) },
                                    color = if (isSelected) accentColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = formatSpeedLabel(preset),
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) accentColor else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Action Row: Reset 1.0x | Done
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        enabled = kotlin.math.abs(sliderVal - 1.0f) >= 0.02f,
                        onClick = { applySpeed(1.0f) }
                    ) {
                        Text("Mặc định (1.0x)", fontWeight = FontWeight.SemiBold)
                    }

                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onDismiss),
                        color = accentColor
                    ) {
                        Text(
                            text = "Xong",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }
}

fun formatSpeedLabel(speed: Float): String {
    val rounded = (speed * 100f).roundToInt() / 100f
    return when {
        rounded % 1f == 0f -> "${rounded.toInt()}.0x"
        (rounded * 10f) % 1f == 0f -> "${"%.1f".format(rounded)}x"
        else -> "${"%.2f".format(rounded)}x"
    }
}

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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val containerColor = if (isDark) Color(0xFF1A1433) else Color.White
    val primaryText = if (isDark) Color.White else Color(0xFF0F172A)
    val secondaryText = if (isDark) Color.White.copy(alpha = 0.68f) else Color(0xFF475569)
    val trackBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE2E8F0)
    val artBitmap = remember(state.albumArt) { state.albumArt?.asImageBitmap() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .shadow(if (isDark) 4.dp else 8.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
            .clickable(onClick = onExpand),
        color = containerColor
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            MusicMiniProgressBar(durationMs = state.durationMs, trackBg = trackBg)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(BrandViolet, BrandPink))),
                    contentAlignment = Alignment.Center
                ) {
                    if (artBitmap != null) {
                        Image(
                            bitmap = artBitmap,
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
                        color = primaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (state.isPlaying) Modifier.basicMarquee() else Modifier
                    )
                    Text(
                        text = state.artist.ifBlank { "Download All" },
                        color = secondaryText,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = if (state.isPlaying) AppVectorIcons.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "Tạm dừng" else "Phát",
                        tint = primaryText,
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppVectorIcons.SkipNext,
                        contentDescription = "Bài tiếp",
                        tint = primaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Tắt nhạc",
                        tint = secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Redesigned Full-Screen Real Music Player with full-bleed blurred thumbnail backdrop,
 * sharp rounded album artwork card, custom speed slider (0.25x-3.0x), Shuffle, Repeat, Timer & Queue!
 */
@Composable
fun FullMusicPlayerOverlay(
    state: MusicPlayerState,
    onMinimize: () -> Unit,
    onShare: (DownloadedMediaItem) -> Unit,
    onOpenExternal: (DownloadedMediaItem) -> Unit,
    onDownloadOnlineTrack: ((DownloadedMediaItem) -> Unit)? = null
) {
    val context = LocalContext.current
    val currentItem = state.currentItem
    if (currentItem == null) {
        onMinimize()
        return
    }

    var showSpeedDialog by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    var showQueueDialog by remember { mutableStateOf(false) }
    var showLyricsDialog by remember { mutableStateOf(false) }

    BackHandler { onMinimize() }

    if (showSpeedDialog) {
        PlaybackSpeedSliderDialog(
            currentSpeed = state.playbackSpeed,
            accentColor = BrandPink,
            onSpeedChanged = { MusicPlayerController.setPlaybackSpeed(context, it) },
            onDismiss = { showSpeedDialog = false }
        )
    }

    if (showTimerDialog) {
        SleepTimerPickerDialog(
            onSetMinutes = { mins ->
                MusicPlayerController.setSleepTimerMinutes(context, mins)
                showTimerDialog = false
            },
            onDismiss = { showTimerDialog = false }
        )
    }

    if (showQueueDialog) {
        MusicQueueDialog(
            playlist = state.playlist,
            currentIndex = state.currentIndex,
            isPlaying = state.isPlaying,
            onSelectTrack = { idx ->
                MusicPlayerController.playAtIndex(context, idx)
                showQueueDialog = false
            },
            onDismiss = { showQueueDialog = false }
        )
    }

    if (showLyricsDialog) {
        LyricsViewerDialog(
            trackKey = currentItem.onlineSourceUrl ?: currentItem.uri.toString(),
            trackTitle = state.title.ifBlank { LibraryThumbnailCache.cleanTrackTitle(currentItem.displayName) },
            trackArtist = state.artist,
            durationMs = state.durationMs,
            onSeekTo = { targetMs -> MusicPlayerController.seekTo(context, targetMs) },
            onDismiss = { showLyricsDialog = false }
        )
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primaryText = if (isDark) Color.White else Color(0xFF0F172A)
    val secondaryText = if (isDark) Color.White.copy(alpha = 0.72f) else Color(0xFF475569)
    val glassSurface = if (isDark) Color.White.copy(alpha = 0.11f) else Color(0xFF0F172A).copy(alpha = 0.06f)
    val glassBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFCBD5E1).copy(alpha = 0.85f)
    val inactiveIcon = if (isDark) Color.White.copy(alpha = 0.52f) else Color(0xFF64748B)
    val sliderTrackInactive = if (isDark) Color.White.copy(alpha = 0.24f) else Color(0xFFCBD5E1)
    val activeCyan = if (isDark) BrandCyan else Color(0xFF0284C7)
    val activePink = if (isDark) BrandPink else Color(0xFFBE185D)
    val art = state.albumArt
    val artBitmap = remember(art) { art?.asImageBitmap() }
    val blurredBackdrop by produceState<ImageBitmap?>(initialValue = null, key1 = art) {
        value = if (art != null) {
            withContext(Dispatchers.Default) { createSoftBlurredBackdrop(art)?.asImageBitmap() }
        } else {
            null
        }
    }
    val scrimBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color(0x99080A14),
                    0.45f to Color(0xBD0A0D19),
                    0.78f to Color(0xE8070911),
                    1.0f to Color(0xFA05070D)
                )
            )
        } else {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xE0F4F7FC),
                    0.45f to Color(0xECF6F9FE),
                    0.78f to Color(0xF6F8FAFC),
                    1.0f to Color(0xFFFFFFFF)
                )
            )
        }
    }
    val fallbackBgBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(listOf(Color(0xFF231144), Color(0xFF111827), Color(0xFF060810)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFEDE9FE), Color(0xFFF3F6FC), Color(0xFFFFFFFF)))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight && maxHeight < 560.dp
        val isCompactHeight = maxHeight < 680.dp
        val horizontalPad = if (maxWidth < 370.dp) 16.dp else 22.dp
        val artworkSize = if (isLandscape) {
            minOf(maxHeight * 0.62f, maxWidth * 0.34f).coerceIn(136.dp, 236.dp)
        } else {
            minOf(maxWidth * 0.66f, maxHeight * 0.33f).coerceIn(144.dp, 268.dp)
        }
        val playBtnSize = if (isCompactHeight || isLandscape) 60.dp else 68.dp

        // Layer 1: Pre-blurred lightweight bitmap backdrop (ZERO runtime GPU RenderEffect blur cost!)
        val bgImg = blurredBackdrop ?: artBitmap
        if (bgImg != null) {
            Image(
                bitmap = bgImg,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimBrush)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(fallbackBgBrush)
            )
        }

        val artworkCard: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .size(artworkSize)
                    .shadow(if (isDark) 22.dp else 14.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(BrandViolet, BrandPink, BrandBlue)))
                    .border(
                        width = 1.5.dp,
                        color = if (isDark) Color.White.copy(alpha = 0.25f) else Color.White,
                        shape = RoundedCornerShape(24.dp)
                    )
                    .clickable { showQueueDialog = true },
                contentAlignment = Alignment.Center
            ) {
                if (artBitmap != null) {
                    Image(
                        bitmap = artBitmap,
                        contentDescription = "Ảnh bìa bài hát — chạm để mở danh sách phát",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = AppVectorIcons.Music,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(artworkSize * 0.32f)
                    )
                }
                // Subtle queue indicator pill on artwork so tapping center thumbnail opens playlist intuitively
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.56f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = AppVectorIcons.QueueMusic,
                            contentDescription = "Mở danh sách phát",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${state.currentIndex + 1}/${state.playlist.size}",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        val trackInfoBlock: @Composable () -> Unit = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = state.title.ifBlank { LibraryThumbnailCache.cleanTrackTitle(currentItem.displayName) },
                    color = primaryText,
                    style = if (isCompactHeight || isLandscape) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (state.isPlaying) Modifier.basicMarquee() else Modifier)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.artist,
                        color = secondaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = glassSurface,
                        modifier = Modifier.border(0.75.dp, glassBorder, RoundedCornerShape(8.dp))
                    ) {
                        val badgeLabel = if (currentItem.isOnlineStream) {
                            val q = state.streamQualityLabel
                            if (!q.isNullOrBlank()) "YouTube • $q" else "YouTube • Trực tuyến"
                        } else {
                            val extLabel = currentItem.displayName.substringAfterLast('.', "M4A").uppercase()
                            "$extLabel • ${Formatter.formatShortFileSize(context, currentItem.sizeBytes)}"
                        }
                        Text(
                            text = badgeLabel,
                            color = primaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                MusicStatusBadgesRow(
                    hiFiBoostEnabled = state.hiFiBoostEnabled,
                    playbackSpeed = state.playbackSpeed,
                    isDark = isDark
                )

                state.errorMessage?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        val controlsSection: @Composable () -> Unit = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight || isLandscape) 6.dp else 10.dp)
            ) {
                MusicFullSeekSection(
                    durationMs = state.durationMs,
                    isDark = isDark,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    glassSurface = glassSurface,
                    glassBorder = glassBorder,
                    sliderTrackInactive = sliderTrackInactive
                )

                // Transport Row: Shuffle | Prev (always prev track!) | Play/Pause | Next | Repeat
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { MusicPlayerController.toggleShuffle(context) }) {
                        Icon(
                            imageVector = AppVectorIcons.Shuffle,
                            contentDescription = "Ngẫu nhiên",
                            tint = if (state.shuffleEnabled) activeCyan else inactiveIcon,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(onClick = { MusicPlayerController.previous(context) }) {
                        Icon(
                            imageVector = AppVectorIcons.SkipPrevious,
                            contentDescription = "Bài trước",
                            tint = primaryText,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(playBtnSize)
                            .shadow(14.dp, CircleShape)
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
                                modifier = Modifier.size(playBtnSize * 0.54f)
                            )
                        }
                    }

                    IconButton(onClick = { MusicPlayerController.next(context) }) {
                        Icon(
                            imageVector = AppVectorIcons.SkipNext,
                            contentDescription = "Bài tiếp",
                            tint = primaryText,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Box(contentAlignment = Alignment.Center) {
                        IconButton(onClick = { MusicPlayerController.cycleRepeatMode(context) }) {
                            Icon(
                                imageVector = AppVectorIcons.Repeat,
                                contentDescription = "Lặp lại",
                                tint = if (state.repeatMode != RepeatMode.OFF) activePink else inactiveIcon,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (state.repeatMode == RepeatMode.ONE) {
                            Text(
                                text = "1",
                                color = activePink,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 6.dp, end = 6.dp)
                            )
                        }
                    }
                }

                // Frosted Glass Pro Toolbar
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, glassBorder, RoundedCornerShape(18.dp)),
                    shape = RoundedCornerShape(18.dp),
                    color = glassSurface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerToolPill(
                            icon = AppVectorIcons.Equalizer,
                            label = if (state.hiFiBoostEnabled) "Hi-Fi ON" else "Hi-Fi",
                            active = state.hiFiBoostEnabled,
                            isDark = isDark,
                            onClick = { MusicPlayerController.toggleHiFiBoost(context) }
                        )

                        PlayerToolPill(
                            icon = AppVectorIcons.Speed,
                            label = formatSpeedLabel(state.playbackSpeed),
                            active = state.playbackSpeed != 1.0f,
                            isDark = isDark,
                            onClick = { showSpeedDialog = true }
                        )

                        PlayerToolPill(
                            icon = AppVectorIcons.Lyrics,
                            label = "Lời bài hát",
                            active = showLyricsDialog,
                            isDark = isDark,
                            onClick = { showLyricsDialog = true }
                        )

                        MusicSleepTimerPill(
                            isDark = isDark,
                            onClick = { showTimerDialog = true }
                        )

                        PlayerToolPill(
                            icon = AppVectorIcons.QueueMusic,
                            label = "Danh sách",
                            active = false,
                            isDark = isDark,
                            onClick = { showQueueDialog = true }
                        )
                    }
                }
            }
        }

        // Layer 2: Responsive Foreground Music Player Content (Portrait + Landscape + Tablet)
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize()
                .widthIn(max = if (isLandscape) 860.dp else 520.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = horizontalPad, vertical = if (isLandscape) 6.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .border(0.75.dp, glassBorder, CircleShape)
                        .clickable(onClick = onMinimize),
                    color = glassSurface
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppVectorIcons.ChevronDown,
                            contentDescription = "Thu nhỏ",
                            tint = primaryText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showQueueDialog = true }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "ĐANG PHÁT NHẠC",
                        color = secondaryText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = "Bài ${state.currentIndex + 1} / ${state.playlist.size}",
                        color = primaryText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(onClick = { onShare(currentItem) }) {
                    Icon(Icons.Default.Share, contentDescription = "Chia sẻ", tint = primaryText)
                }
                if (currentItem.isOnlineStream && onDownloadOnlineTrack != null) {
                    IconButton(onClick = { onDownloadOnlineTrack(currentItem) }) {
                        Icon(AppVectorIcons.Download, contentDescription = "Tải bài này", tint = activePink)
                    }
                } else {
                    IconButton(onClick = { onOpenExternal(currentItem) }) {
                        Icon(AppVectorIcons.OpenExternal, contentDescription = "Mở app ngoài", tint = primaryText)
                    }
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        artworkCard()
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        trackInfoBlock()
                        controlsSection()
                    }
                }
            } else {
                artworkCard()
                trackInfoBlock()
                controlsSection()
            }
        }
    }
}

@Composable
private fun PlayerToolPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val activeTint = if (isDark) BrandCyan else BrandViolet
    val idleIconTint = if (isDark) Color.White.copy(alpha = 0.88f) else Color(0xFF334155)
    val idleTextTint = if (isDark) Color.White.copy(alpha = 0.8f) else Color(0xFF475569)

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) activeTint else idleIconTint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = if (active) activeTint else idleTextTint,
            fontSize = 9.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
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
    val safe = secTotal.coerceAtLeast(0L)
    val hours = safe / 3600L
    val min = (safe % 3600L) / 60L
    val sec = safe % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, min, sec)
    } else {
        "%02d:%02d".format(min, sec)
    }
}

private fun formatMinutesLabel(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "${h}g ${m}p"
        h > 0 -> "$h giờ"
        else -> "$minutes phút"
    }
}

@Composable
private fun SleepTimerPickerDialog(
    onSetMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val activeRemainingSec by MusicPlayerController.sleepTimerRemainingSec.collectAsStateWithLifecycle()
    val initialMins = remember {
        if (activeRemainingSec > 0L) ((activeRemainingSec + 59L) / 60L).toInt().coerceIn(1, 480) else 30
    }
    var minutes by remember { mutableIntStateOf(initialMins) }
    var textInput by remember { mutableStateOf(initialMins.toString()) }

    val updateMinutes: (Int) -> Unit = { raw ->
        val clamped = raw.coerceIn(1, 480)
        minutes = clamped
        textInput = clamped.toString()
    }

    val presetRows = remember {
        listOf(
            listOf(10, 15, 30),
            listOf(45, 60, 90)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val accentText = if (isDark) BrandEmerald else Color(0xFF047857)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Hẹn giờ tắt nhạc",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Tùy chỉnh số phút bất kỳ (1 – 480 phút)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Active countdown banner when a timer is running
                if (activeRemainingSec > 0L) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = BrandEmerald.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Đang chạy • còn ${formatSeconds(activeRemainingSec)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = accentText
                            )
                            Text(
                                text = "Tắt ngay",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSetMinutes(0) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Fine-tune Stepper (-5 | -1 | Hero Readout | +1 | +5)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimerStepButton(label = "−5", onClick = { updateMinutes(minutes - 5) })
                    TimerStepButton(label = "−1", onClick = { updateMinutes(minutes - 1) })
                    Surface(
                        modifier = Modifier.width(106.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = BrandEmerald.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = formatMinutesLabel(minutes),
                            color = accentText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                        )
                    }
                    TimerStepButton(label = "+1", onClick = { updateMinutes(minutes + 1) })
                    TimerStepButton(label = "+5", onClick = { updateMinutes(minutes + 5) })
                }

                // Smooth Slider (1..120 min) + Direct Numeric Input for any custom value up to 480 min
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Slider(
                        value = minutes.coerceIn(1, 120).toFloat(),
                        onValueChange = { updateMinutes(it.roundToInt()) },
                        valueRange = 1f..120f,
                        colors = SliderDefaults.colors(
                            thumbColor = BrandEmerald,
                            activeTrackColor = BrandEmerald,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Nhập số phút:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                textInput = digits
                                digits.toIntOrNull()?.let { parsed ->
                                    if (parsed in 1..480) {
                                        minutes = parsed
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            placeholder = { Text("1–480", style = MaterialTheme.typography.bodySmall) },
                            suffix = { Text("phút", style = MaterialTheme.typography.labelSmall) },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BrandEmerald,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Quick 2x3 Preset Grid
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presetRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { preset ->
                                val isSelected = minutes == preset
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) BrandEmerald else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(11.dp)
                                        )
                                        .clickable { updateMinutes(preset) },
                                    color = if (isSelected) BrandEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${preset}p",
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) BrandEmerald else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Hủy", fontWeight = FontWeight.SemiBold)
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val finalMins = textInput.toIntOrNull()?.coerceIn(1, 480) ?: minutes
                                onSetMinutes(finalMins)
                            },
                        color = BrandEmerald
                    ) {
                        Text(
                            text = "Đặt ${formatMinutesLabel(textInput.toIntOrNull()?.coerceIn(1, 480) ?: minutes)}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimerStepButton(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun MusicMiniProgressBar(
    durationMs: Int,
    trackBg: Color
) {
    val positionMs by MusicPlayerController.positionMs.collectAsStateWithLifecycle()
    val progress = if (durationMs > 0) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp),
        color = BrandPink,
        trackColor = trackBg
    )
}

@Composable
private fun LyricsViewerDialog(
    trackKey: String,
    trackTitle: String,
    trackArtist: String,
    durationMs: Int,
    onSeekTo: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val activeAccent = if (isDark) BrandPink else Color(0xFFBE185D)
    val syncBadgeColor = if (isDark) BrandCyan else Color(0xFF0284C7)
    val emeraldAccent = if (isDark) BrandEmerald else Color(0xFF047857)

    val defaultQuery = remember(trackTitle, trackArtist) {
        LyricsFetcher.buildDefaultQuery(trackTitle, trackArtist)
    }
    var searchInput by remember(defaultQuery) { mutableStateOf(defaultQuery) }
    var activeQuery by remember(defaultQuery) { mutableStateOf(defaultQuery) }
    var searchTrigger by remember { mutableIntStateOf(0) }

    var isLoading by remember { mutableStateOf(true) }
    var candidates by remember { mutableStateOf<List<LyricsResult>>(emptyList()) }
    var selectedCandidateIdx by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Per-track saved sync offset (ms): positive = lyrics delayed (for MV intro), negative = lyrics earlier
    var offsetMs by remember(trackKey) { mutableIntStateOf(AppPreferences.getLyricsOffsetMs(context, trackKey)) }
    var isCalibratingLine by remember { mutableStateOf(false) }

    val updateOffset: (Int) -> Unit = { newOffset ->
        val clamped = newOffset.coerceIn(-120_000, 120_000)
        offsetMs = clamped
        AppPreferences.setLyricsOffsetMs(context, trackKey, clamped)
    }

    val lyricsResult = candidates.getOrNull(selectedCandidateIdx)

    LaunchedEffect(activeQuery, searchTrigger) {
        if (activeQuery.isBlank()) {
            isLoading = false
            candidates = emptyList()
            selectedCandidateIdx = 0
            errorMsg = "Hãy nhập tên bài hát để tìm lời."
            return@LaunchedEffect
        }
        isLoading = true
        errorMsg = null
        LyricsFetcher.searchLyricsCandidates(activeQuery, durationMs)
            .onSuccess { list ->
                candidates = list
                selectedCandidateIdx = 0
                isLoading = false
                if (list.isEmpty()) {
                    errorMsg = "Chưa tìm thấy lời cho \"$activeQuery\". Hãy thử rút gọn tên bài hát rồi bấm Tìm."
                }
            }
            .onFailure {
                candidates = emptyList()
                selectedCandidateIdx = 0
                isLoading = false
                errorMsg = "Không thể kết nối máy chủ lời bài hát. Vui lòng thử lại."
            }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            val dialogMaxHeight = (maxHeight * 0.88f).coerceIn(360.dp, 740.dp)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .heightIn(max = dialogMaxHeight),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                ) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Lời bài hát",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (candidates.size > 1) {
                                    Surface(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                selectedCandidateIdx = (selectedCandidateIdx + 1) % candidates.size
                                            },
                                        color = syncBadgeColor.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "Đổi bản (${selectedCandidateIdx + 1}/${candidates.size})",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = syncBadgeColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = lyricsResult?.let {
                                    val artistPart = if (it.artistName.isNotBlank()) " • ${it.artistName}" else ""
                                    val durPart = if (it.durationSec > 10.0) " • ${formatSeconds(it.durationSec.toLong())}" else ""
                                    "${it.trackName}$artistPart$durPart"
                                } ?: trackTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Đóng",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Editable Search Bar so user can refine lyrics query anytime
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchInput,
                            onValueChange = { searchInput = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Tên bài hát / ca sĩ...", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    keyboardController?.hide()
                                    activeQuery = searchInput.trim()
                                    searchTrigger++
                                }
                            ),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = activeAccent,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            )
                        )
                        Surface(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    keyboardController?.hide()
                                    activeQuery = searchInput.trim()
                                    searchTrigger++
                                },
                            color = activeAccent
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Tìm",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }

                    // Sync Calibration Controls (shown whenever synced lyrics are loaded)
                    if (lyricsResult?.hasSynced == true && !isLoading) {
                        val mvDiffMs = if (durationMs > 30_000 && lyricsResult.durationSec > 30.0) {
                            durationMs - (lyricsResult.durationSec * 1000.0).toInt()
                        } else 0

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Fine-tune -0.5s | Offset readout (tap to reset) | +0.5s
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                            .clickable { updateOffset(offsetMs - 500) },
                                        color = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        Text(
                                            text = "−0.5s",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { updateOffset(0) },
                                        color = if (offsetMs != 0) syncBadgeColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        val offsetSec = offsetMs / 1000f
                                        val label = if (offsetMs == 0) "0.0s" else String.format(Locale.US, "%+.1fs", offsetSec)
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (offsetMs != 0) syncBadgeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                            .clickable { updateOffset(offsetMs + 500) },
                                        color = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        Text(
                                            text = "+0.5s",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                // 1-tap Calibrate Mode: tap the line currently being sung to auto-sync the whole song!
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .border(
                                            width = 1.dp,
                                            color = if (isCalibratingLine) emeraldAccent else MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                        .clickable { isCalibratingLine = !isCalibratingLine },
                                    color = if (isCalibratingLine) emeraldAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Text(
                                        text = if (isCalibratingLine) "Chạm câu đang hát..." else "Khớp tự động",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isCalibratingLine) emeraldAccent else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            if (isCalibratingLine) {
                                Text(
                                    text = "Hãy chạm đúng câu ca sĩ đang hát lúc này — app sẽ tự động hiệu chỉnh & lưu chuẩn cho toàn bộ bài!",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = emeraldAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else if (offsetMs == 0 && mvDiffMs in 4_000..45_000) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { updateOffset(mvDiffMs) },
                                    color = syncBadgeColor.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "Gợi ý: MV dài hơn bản gốc +${mvDiffMs / 1000}s (có thể có intro) • Chạm để tự khớp +${mvDiffMs / 1000}s",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = syncBadgeColor,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Lyrics Body
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 200.dp)
                    ) {
                        when {
                            isLoading -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 44.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(color = activeAccent, strokeWidth = 3.dp)
                                    Text(
                                        text = "Đang tìm lời bài hát...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            lyricsResult?.hasSynced == true -> {
                                SyncedLyricsList(
                                    lines = lyricsResult.syncedLines,
                                    offsetMs = offsetMs,
                                    isCalibratingLine = isCalibratingLine,
                                    activeAccent = activeAccent,
                                    emeraldAccent = emeraldAccent,
                                    isDark = isDark,
                                    onCalibrateLine = { lineTimeMs, livePosMs ->
                                        updateOffset(livePosMs - lineTimeMs)
                                        isCalibratingLine = false
                                    },
                                    onSeekTo = onSeekTo
                                )
                            }

                            lyricsResult?.hasLyrics == true -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 18.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = lyricsResult.plainLyrics,
                                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 28.sp),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            else -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 36.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = errorMsg ?: "Không tìm thấy lời bài hát.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsList(
    lines: List<com.congdu.downloadall.data.LyricLine>,
    offsetMs: Int,
    isCalibratingLine: Boolean,
    activeAccent: Color,
    emeraldAccent: Color,
    isDark: Boolean,
    onCalibrateLine: (lineTimeMs: Int, livePositionMs: Int) -> Unit,
    onSeekTo: (Int) -> Unit
) {
    val positionMs by MusicPlayerController.positionMs.collectAsStateWithLifecycle()
    val adjustedPosition = positionMs - offsetMs
    val activeIdx = remember(adjustedPosition, lines) {
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= adjustedPosition + 250) idx = i else break
        }
        idx
    }
    val listState = rememberLazyListState()

    LaunchedEffect(activeIdx, isCalibratingLine) {
        if (!isCalibratingLine && activeIdx >= 0) {
            val target = (activeIdx - 2).coerceAtLeast(0)
            runCatching { listState.animateScrollToItem(target) }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        itemsIndexed(lines, key = { idx, line -> "${idx}_${line.timeMs}" }) { idx, line ->
            val isCurrent = idx == activeIdx
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .then(
                        if (isCalibratingLine) {
                            Modifier.border(0.75.dp, emeraldAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        } else Modifier
                    )
                    .clickable {
                        if (isCalibratingLine) {
                            onCalibrateLine(line.timeMs, positionMs)
                        } else {
                            onSeekTo((line.timeMs + offsetMs).coerceAtLeast(0))
                        }
                    },
                color = if (isCurrent) {
                    activeAccent.copy(alpha = if (isDark) 0.18f else 0.11f)
                } else {
                    Color.Transparent
                }
            ) {
                Text(
                    text = line.text,
                    style = if (isCurrent) {
                        MaterialTheme.typography.titleMedium.copy(lineHeight = 26.sp)
                    } else {
                        MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp)
                    },
                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Medium,
                    color = if (isCurrent) {
                        activeAccent
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = if (idx < activeIdx) 0.55f else 0.84f)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun MusicQueueDialog(
    playlist: List<DownloadedMediaItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    onSelectTrack: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val activeAccent = if (isDark) BrandPink else Color(0xFFBE185D)
    val deviceAccent = if (isDark) BrandViolet else Color(0xFF6D28D9)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0)
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            val dialogMaxHeight = (maxHeight * 0.84f).coerceIn(320.dp, 680.dp)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .heightIn(max = dialogMaxHeight),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                ) {
                    // Spacious Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Danh sách phát",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "${playlist.size} bài",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (currentIndex in playlist.indices) {
                                Text(
                                    text = "Đang chọn bài ${currentIndex + 1} / ${playlist.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Đóng",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Wide Scrollable Playlist with Rich Track Details
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 14.dp)
                    ) {
                        itemsIndexed(playlist, key = { idx, it -> "${idx}_${it.uri}" }) { idx, track ->
                            val isCurrent = idx == currentIndex
                            val cleanTitle = remember(track.displayName, track.isOnlineStream) {
                                if (track.isOnlineStream) track.displayName
                                else LibraryThumbnailCache.cleanTrackTitle(track.displayName)
                            }
                            val extLabel = remember(track.displayName, track.isOnlineStream) {
                                if (track.isOnlineStream) "ONLINE"
                                else track.displayName.substringAfterLast('.', "AUDIO").uppercase().take(5)
                            }
                            val durLabel = remember(track.durationMs, track.onlineDurationText) {
                                track.onlineDurationText?.takeIf { it.isNotBlank() }
                                    ?: LibraryThumbnailCache.formatDuration(track.durationMs)
                            }
                            val sizeLabel = remember(track.sizeBytes, track.isOnlineStream, track.onlineAuthor) {
                                if (track.isOnlineStream) {
                                    track.onlineAuthor?.takeIf { it.isNotBlank() } ?: "YouTube Music"
                                } else {
                                    Formatter.formatShortFileSize(context, track.sizeBytes)
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = if (isCurrent) 1.25.dp else 0.75.dp,
                                        color = if (isCurrent) activeAccent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onSelectTrack(idx) },
                                color = if (isCurrent) {
                                    BrandViolet.copy(alpha = if (isDark) 0.22f else 0.10f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isCurrent) activeAccent.copy(alpha = 0.18f)
                                                else MaterialTheme.colorScheme.surfaceContainerHigh
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (isCurrent) "▶" else "${idx + 1}",
                                            color = if (isCurrent) activeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = if (isCurrent) 12.sp else 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = cleanTitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isCurrent) activeAccent else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                                            ) {
                                                Text(
                                                    text = extLabel,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                )
                                            }
                                            if (track.isFromDevice) {
                                                Surface(
                                                    shape = RoundedCornerShape(5.dp),
                                                    color = deviceAccent.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = "Trong máy",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = deviceAccent,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                    )
                                                }
                                            }
                                            val meta = if (durLabel.isNotEmpty()) "$durLabel • $sizeLabel" else sizeLabel
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (isCurrent) {
                                        Surface(
                                            shape = CircleShape,
                                            color = activeAccent.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = if (isPlaying) "Đang phát" else "Tạm dừng",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = activeAccent,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicFullSeekSection(
    durationMs: Int,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    glassSurface: Color,
    glassBorder: Color,
    sliderTrackInactive: Color
) {
    val context = LocalContext.current
    val livePositionMs by MusicPlayerController.positionMs.collectAsStateWithLifecycle()
    var isSeeking by remember { mutableStateOf(false) }
    var dragPos by remember { mutableIntStateOf(0) }
    val displayPos = if (isSeeking) dragPos else livePositionMs
    val safeDuration = durationMs.coerceAtLeast(1)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Slider(
            value = displayPos.coerceIn(0, safeDuration).toFloat(),
            onValueChange = {
                isSeeking = true
                dragPos = it.toInt()
            },
            onValueChangeFinished = {
                MusicPlayerController.seekTo(context, dragPos)
                isSeeking = false
            },
            valueRange = 0f..safeDuration.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = if (isDark) Color.White else BrandViolet,
                activeTrackColor = BrandPink,
                inactiveTrackColor = sliderTrackInactive
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatMillis(displayPos),
                color = primaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )

            // Dedicated -10s / +10s Quick Seek Pills (always crisp & reachable on any screen width!)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .border(0.75.dp, glassBorder, CircleShape)
                        .clickable { MusicPlayerController.seekBy(context, -10_000) },
                    color = glassSurface
                ) {
                    Text(
                        text = "−10s",
                        color = primaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp)
                    )
                }
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .border(0.75.dp, glassBorder, CircleShape)
                        .clickable { MusicPlayerController.seekBy(context, 10_000) },
                    color = glassSurface
                ) {
                    Text(
                        text = "+10s",
                        color = primaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp)
                    )
                }
            }

            Text(
                text = formatMillis(durationMs),
                color = secondaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun MusicStatusBadgesRow(
    hiFiBoostEnabled: Boolean,
    playbackSpeed: Float,
    isDark: Boolean
) {
    val sleepRemaining by MusicPlayerController.sleepTimerRemainingSec.collectAsStateWithLifecycle()
    if (playbackSpeed != 1.0f || sleepRemaining > 0L || hiFiBoostEnabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hiFiBoostEnabled) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BrandViolet.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = "Hi-Fi Boost",
                        color = if (isDark) BrandPink else BrandViolet,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (playbackSpeed != 1.0f) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BrandCyan.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = "Tốc độ ${formatSpeedLabel(playbackSpeed)}",
                        color = if (isDark) BrandCyan else Color(0xFF0284C7),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (sleepRemaining > 0L) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BrandEmerald.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = "Tắt sau ${formatSeconds(sleepRemaining)}",
                        color = if (isDark) BrandEmerald else Color(0xFF059669),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicSleepTimerPill(
    isDark: Boolean,
    onClick: () -> Unit
) {
    val sleepRemaining by MusicPlayerController.sleepTimerRemainingSec.collectAsStateWithLifecycle()
    PlayerToolPill(
        icon = AppVectorIcons.Timer,
        label = if (sleepRemaining > 0L) formatSeconds(sleepRemaining) else "Hẹn giờ",
        active = sleepRemaining > 0L,
        isDark = isDark,
        onClick = onClick
    )
}

/**
 * Creates a tiny pre-blurred backdrop bitmap ONCE per track (<1ms on CPU) so Compose draws
 * a regular hardware-scaled image with ZERO per-frame GPU RenderEffect blur overhead.
 */
private fun createSoftBlurredBackdrop(source: Bitmap): Bitmap? = runCatching {
    val targetW = 48
    val targetH = ((source.height.toFloat() / source.width.coerceAtLeast(1)) * targetW)
        .roundToInt()
        .coerceIn(28, 72)
    val small = Bitmap.createScaledBitmap(source, targetW, targetH, true)
    val out = if (small.config == Bitmap.Config.ARGB_8888 && small.isMutable) {
        small
    } else {
        small.copy(Bitmap.Config.ARGB_8888, true).also {
            if (small !== source) small.recycle()
        }
    }
    val w = out.width
    val h = out.height
    val pixels = IntArray(w * h)
    val temp = IntArray(w * h)
    out.getPixels(pixels, 0, w, 0, 0, w, h)

    // Fast 2-pass separable box blur (radius = 3 on 48px bitmap ≈ smooth 32dp full-screen blur!)
    val radius = 3
    repeat(2) {
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                val xStart = (x - radius).coerceAtLeast(0)
                val xEnd = (x + radius).coerceAtMost(w - 1)
                for (ix in xStart..xEnd) {
                    val c = pixels[row + ix]
                    r += (c shr 16) and 0xFF
                    g += (c shr 8) and 0xFF
                    b += c and 0xFF
                    count++
                }
                temp[row + x] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            for (y in 0 until h) {
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                val yStart = (y - radius).coerceAtLeast(0)
                val yEnd = (y + radius).coerceAtMost(h - 1)
                for (iy in yStart..yEnd) {
                    val c = temp[iy * w + x]
                    r += (c shr 16) and 0xFF
                    g += (c shr 8) and 0xFF
                    b += c and 0xFF
                    count++
                }
                pixels[y * w + x] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
            }
        }
    }
    out.setPixels(pixels, 0, w, 0, 0, w, h)
    out
}.getOrNull()
