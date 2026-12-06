package com.congdu.downloadall.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.congdu.downloadall.EngineState
import com.congdu.downloadall.data.AppPreferences
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.data.LinkPreviewFetcher
import com.congdu.downloadall.data.MediaSearchEngine
import com.congdu.downloadall.data.MediaSearchResult
import com.congdu.downloadall.data.SavedMediaKind
import com.congdu.downloadall.data.SearchPageCursor
import com.congdu.downloadall.data.SearchSource
import com.congdu.downloadall.service.MusicPlayerController
import com.congdu.downloadall.ui.theme.BrandPink
import com.congdu.downloadall.ui.theme.BrandViolet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Converts a YouTube search result into a streamable track for MusicPlaybackService.
 */
fun MediaSearchResult.toOnlineMusicTrack(): DownloadedMediaItem {
    return DownloadedMediaItem(
        uri = Uri.parse(videoUrl),
        displayName = title,
        sizeBytes = 0L,
        dateAddedSeconds = System.currentTimeMillis() / 1000L,
        kind = SavedMediaKind.AUDIO,
        mimeType = "audio/mp4",
        durationMs = parseDurationTextToMs(durationText),
        isFromDevice = false,
        onlineSourceUrl = videoUrl,
        onlineAuthor = author.ifBlank { "YouTube Music" },
        onlineThumbnailUrl = thumbnailUrl,
        onlineDurationText = durationText.ifBlank { null }
    )
}

private fun parseDurationTextToMs(raw: String): Long {
    val parts = raw.trim().split(":").mapNotNull { it.toLongOrNull() }
    return when (parts.size) {
        2 -> (parts[0] * 60L + parts[1]) * 1000L
        3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
        else -> 0L
    }
}

/**
 * Dedicated YouTube Music-style tab: search YouTube songs, stream ad-free in background
 * (with lock-screen controls, queue, +-10s seek, sleep timer, Hi-Fi), resume recent listens,
 * and download any track as Audio with 1 tap!
 */
@Composable
fun YouTubeMusicTab(
    engineState: EngineState,
    onPlayOnlineQueue: (tracks: List<MediaSearchResult>, startIndex: Int) -> Unit,
    onDownloadTrackAudio: (MediaSearchResult) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val pinkAccent = if (isDark) BrandPink else Color(0xFFBE185D)
    val violetAccent = if (isDark) BrandViolet else Color(0xFF6D28D9)

    val musicState by MusicPlayerController.state.collectAsStateWithLifecycle()
    val activeOnlineUrl = musicState.currentItem?.onlineSourceUrl

    var query by rememberSaveable { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var showSuggestions by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<MediaSearchResult>>(emptyList()) }
    var nextCursor by remember { mutableStateOf<SearchPageCursor?>(null) }
    var reachedEnd by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var activeSearchKey by remember { mutableStateOf("") }
    var recentTracks by remember { mutableStateOf(AppPreferences.loadRecentOnlineTracks(context)) }

    // Debounced live YouTube autocomplete suggestions while typing
    LaunchedEffect(query, showSuggestions) {
        val trimmed = query.trim()
        if (!showSuggestions || trimmed.length < 2) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(220L)
        suggestions = MediaSearchEngine.fetchSuggestions(trimmed, limit = 7)
    }

    val quickChips = remember {
        listOf(
            "Nhạc trẻ Remix",
            "Lofi chill",
            "Ballad Việt",
            "Acoustic",
            "Bolero trữ tình",
            "US-UK Hits"
        )
    }

    val runSearch: (String) -> Unit = { rawQuery ->
        val trimmed = rawQuery.trim()
        if (trimmed.isNotBlank()) {
            showSuggestions = false
            suggestions = emptyList()
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            query = trimmed
            isSearching = true
            isLoadingMore = false
            searchError = null
            nextCursor = null
            reachedEnd = false
            activeSearchKey = trimmed
            scope.launch {
                val res = MediaSearchEngine.searchPage(trimmed, SearchSource.YOUTUBE, cursor = null)
                if (activeSearchKey != trimmed) return@launch
                isSearching = false
                res.onSuccess { page ->
                    searchResults = page.items
                    nextCursor = page.nextCursor
                    reachedEnd = page.nextCursor == null && page.items.isNotEmpty()
                    if (page.items.isEmpty()) {
                        searchError = "Không tìm thấy bài hát phù hợp cho \"$trimmed\""
                    }
                }.onFailure { err ->
                    searchResults = emptyList()
                    nextCursor = null
                    searchError = "Lỗi tìm kiếm: ${err.message}"
                }
            }
        }
    }

    val loadMore: () -> Unit = {
        val cursor = nextCursor
        val currentKey = activeSearchKey
        if (cursor != null && !isSearching && !isLoadingMore && currentKey.isNotBlank()) {
            isLoadingMore = true
            scope.launch {
                val res = MediaSearchEngine.searchPage(currentKey, SearchSource.YOUTUBE, cursor = cursor)
                if (activeSearchKey != currentKey) return@launch
                isLoadingMore = false
                res.onSuccess { page ->
                    val existingIds = searchResults.mapTo(HashSet()) { it.id }
                    val fresh = page.items.filter { it.id !in existingIds }
                    if (fresh.isNotEmpty()) {
                        searchResults = searchResults + fresh
                    }
                    nextCursor = if (fresh.isNotEmpty()) page.nextCursor else null
                    if (nextCursor == null) reachedEnd = true
                }.onFailure { err ->
                    Toast.makeText(context, "Không thể tải thêm: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val playFromList: (List<MediaSearchResult>, Int) -> Unit = { list, idx ->
        val picked = list.getOrNull(idx)
        if (picked != null) {
            showSuggestions = false
            suggestions = emptyList()
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            if (engineState !is EngineState.Ready) {
                Toast.makeText(context, "Lõi phát nhạc đang khởi tạo, vui lòng đợi vài giây...", Toast.LENGTH_SHORT).show()
            } else {
                recentTracks = AppPreferences.addRecentOnlineTrack(context, picked)
                onPlayOnlineQueue(list, idx)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Nghe nhạc",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Surface(
                        shape = CircleShape,
                        color = pinkAccent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "Không quảng cáo",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = pinkAccent,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "Tìm kiếm & phát nhạc nền trực tiếp từ YouTube",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. Search Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    showSuggestions = it.trim().length >= 2
                    if (it.isBlank()) {
                        suggestions = emptyList()
                        searchResults = emptyList()
                        nextCursor = null
                        reachedEnd = false
                        searchError = null
                        activeSearchKey = ""
                    }
                },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        "Tìm tên bài hát, ca sĩ, bản remix...",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = {
                            query = ""
                            showSuggestions = false
                            suggestions = emptyList()
                            searchResults = emptyList()
                            nextCursor = null
                            reachedEnd = false
                            searchError = null
                            activeSearchKey = ""
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = "Xóa", modifier = Modifier.size(16.dp))
                        }
                    }
                } else null,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = pinkAccent,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )

            Box(
                modifier = Modifier
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(BrandViolet, BrandPink)))
                    .clickable(enabled = query.isNotBlank() && !isSearching) { runSearch(query) }
                    .padding(horizontal = 16.dp),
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

        // Live Autocomplete Suggestions Dropdown
        if (showSuggestions && suggestions.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    suggestions.forEachIndexed { idx, suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { runSearch(suggestion) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = pinkAccent.copy(alpha = 0.8f),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (idx < suggestions.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 3. Quick Mood / Genre Discovery Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickChips.forEach { chip ->
                val isSelected = activeSearchKey.equals(chip, ignoreCase = true)
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) pinkAccent else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                        .clickable { runSearch(chip) },
                    color = if (isSelected) pinkAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = chip,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) pinkAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (isSearching) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(CircleShape),
                color = BrandPink
            )
        }

        searchError?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        // 4. Main Content: Search Results OR Recent Played List
        when {
            searchResults.isNotEmpty() -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    item(key = "results_header") {
                        Text(
                            text = "Kết quả cho \"$activeSearchKey\" (${searchResults.size} bài) • Chạm để nghe ngay",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }

                    itemsIndexed(searchResults, key = { idx, item -> "yt_${idx}_${item.id}" }) { idx, item ->
                        YouTubeMusicTrackRow(
                            item = item,
                            isActive = activeOnlineUrl == item.videoUrl,
                            isPlaying = activeOnlineUrl == item.videoUrl && musicState.isPlaying,
                            pinkAccent = pinkAccent,
                            violetAccent = violetAccent,
                            isDark = isDark,
                            onPlay = { playFromList(searchResults, idx) },
                            onDownload = { onDownloadTrackAudio(item) }
                        )
                    }

                    if (nextCursor != null) {
                        item(key = "load_more") {
                            OutlinedButton(
                                onClick = loadMore,
                                enabled = !isLoadingMore,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (isLoadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Đang tải thêm bài hát...", fontWeight = FontWeight.SemiBold)
                                } else {
                                    Text("Tải thêm bài hát", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else if (reachedEnd) {
                        item(key = "end_marker") {
                            Text(
                                text = "Đã hiển thị hết kết quả tìm kiếm.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            recentTracks.isNotEmpty() && !isSearching -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    item(key = "recent_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Nghe gần đây (${recentTracks.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = {
                                    AppPreferences.clearRecentOnlineTracks(context)
                                    recentTracks = emptyList()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Xóa lịch sử",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    itemsIndexed(recentTracks, key = { idx, item -> "rec_${idx}_${item.id}" }) { idx, item ->
                        YouTubeMusicTrackRow(
                            item = item,
                            isActive = activeOnlineUrl == item.videoUrl,
                            isPlaying = activeOnlineUrl == item.videoUrl && musicState.isPlaying,
                            pinkAccent = pinkAccent,
                            violetAccent = violetAccent,
                            isDark = isDark,
                            onPlay = { playFromList(recentTracks, idx) },
                            onDownload = { onDownloadTrackAudio(item) }
                        )
                    }
                }
            }

            !isSearching -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(BrandViolet, BrandPink))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppVectorIcons.Music,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Text(
                            text = "Nghe nhạc YouTube nền miễn phí",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Nhập tên bài hát, ca sĩ hoặc chọn gợi ý phía trên để phát ngay cả khi tắt màn hình — thích bài nào bấm tải về 1 chạm.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeMusicTrackRow(
    item: MediaSearchResult,
    isActive: Boolean,
    isPlaying: Boolean,
    pinkAccent: Color,
    violetAccent: Color,
    isDark: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, key1 = item.thumbnailUrl) {
        val url = item.thumbnailUrl
        if (!url.isNullOrBlank()) {
            value = LinkPreviewFetcher.loadThumbnail(context, url, maxWidth = 320)
        }
    }
    val thumbImg = remember(thumb) { thumb?.asImageBitmap() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (isActive) 1.25.dp else 1.dp,
                color = if (isActive) pinkAccent.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onPlay),
        color = if (isActive) {
            BrandViolet.copy(alpha = if (isDark) 0.22f else 0.09f)
        } else {
            MaterialTheme.colorScheme.surface
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail with Duration & Play overlay
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .height(58.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(BrandViolet, BrandPink))),
                contentAlignment = Alignment.Center
            ) {
                if (thumbImg != null) {
                    Image(
                        bitmap = thumbImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = AppVectorIcons.Music,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (isActive) BrandPink.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.56f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) AppVectorIcons.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (item.durationText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.76f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = item.durationText,
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            // Track title & channel
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isActive) pinkAccent else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isActive) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = pinkAccent.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (isPlaying) "Đang phát" else "Đang chọn",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = pinkAccent,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = item.author.ifBlank { "YouTube" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            // 1-tap Download as Audio button
            IconButton(onClick = onDownload) {
                Icon(
                    imageVector = AppVectorIcons.Download,
                    contentDescription = "Tải nhạc về máy",
                    tint = violetAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
