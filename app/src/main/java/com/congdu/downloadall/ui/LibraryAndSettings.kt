package com.congdu.downloadall.ui

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.congdu.downloadall.BuildConfig
import com.congdu.downloadall.DownloadAllApp
import com.congdu.downloadall.EngineState
import com.congdu.downloadall.data.AppPreferences
import com.congdu.downloadall.data.AppReleaseInfo
import com.congdu.downloadall.data.AppThemeMode
import com.congdu.downloadall.data.CookiePlatform
import com.congdu.downloadall.data.CookieStorage
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.data.LibrarySortMode
import com.congdu.downloadall.data.LibraryThumbnailCache
import com.congdu.downloadall.data.MediaTechInfo
import com.congdu.downloadall.data.SavedMediaKind
import com.congdu.downloadall.data.StorageMode
import com.congdu.downloadall.data.StorageSettings
import com.congdu.downloadall.ui.theme.BrandAmber
import com.congdu.downloadall.ui.theme.BrandBlue
import com.congdu.downloadall.ui.theme.BrandCyan
import com.congdu.downloadall.ui.theme.BrandEmerald
import com.congdu.downloadall.ui.theme.BrandPink
import com.congdu.downloadall.ui.theme.BrandViolet
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RedesignedLibraryTab(
    items: List<DownloadedMediaItem>,
    storageSettings: StorageSettings,
    includeDeviceAudio: Boolean,
    onToggleDeviceAudio: () -> Unit,
    onRefresh: () -> Unit,
    onOpenItem: (DownloadedMediaItem, List<DownloadedMediaItem>) -> Unit,
    onOpenExternal: (DownloadedMediaItem) -> Unit,
    onShareItem: (DownloadedMediaItem) -> Unit,
    onRequestDeleteItem: (DownloadedMediaItem) -> Unit
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val devicePillAccent = if (isDark) BrandPink else Color(0xFFBE185D)
    val sortAccent = if (isDark) BrandCyan else Color(0xFF0284C7)
    val dateFormat = remember { SimpleDateFormat("dd/MM", Locale.getDefault()) }
    var selectedFilter by remember { mutableStateOf<SavedMediaKind?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(AppPreferences.getLibrarySortMode(context)) }
    var showSortMenu by remember { mutableStateOf(false) }

    val videoCount = remember(items) { items.count { it.kind == SavedMediaKind.VIDEO } }
    val audioCount = remember(items) { items.count { it.kind == SavedMediaKind.AUDIO } }
    val imageCount = remember(items) { items.count { it.kind == SavedMediaKind.IMAGE } }
    val deviceAudioCount = remember(items) { items.count { it.isFromDevice } }

    val filteredItems = remember(items, selectedFilter, searchQuery, sortMode) {
        val filtered = items.filter { item ->
            val matchKind = selectedFilter == null || item.kind == selectedFilter
            val matchQuery = searchQuery.isBlank() ||
                item.displayName.contains(searchQuery.trim(), ignoreCase = true)
            matchKind && matchQuery
        }
        when (sortMode) {
            LibrarySortMode.DATE_DESC -> filtered.sortedByDescending { it.dateAddedSeconds }
            LibrarySortMode.DATE_ASC -> filtered.sortedBy { it.dateAddedSeconds }
            LibrarySortMode.NAME_ASC -> filtered.sortedBy {
                LibraryThumbnailCache.cleanTrackTitle(it.displayName).lowercase(Locale.getDefault())
            }
            LibrarySortMode.NAME_DESC -> filtered.sortedByDescending {
                LibraryThumbnailCache.cleanTrackTitle(it.displayName).lowercase(Locale.getDefault())
            }
            LibrarySortMode.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            LibrarySortMode.SIZE_ASC -> filtered.sortedBy { it.sizeBytes }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Clean Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Thư viện",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = "${filteredItems.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                val folderSubtitle = if (storageSettings.mode == StorageMode.CUSTOM && !storageSettings.customDisplayPath.isNullOrBlank()) {
                    storageSettings.customDisplayPath
                } else {
                    "Download/Download All → Videos • Musics • Images"
                }
                Text(
                    text = folderSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .border(
                            width = 1.dp,
                            color = if (includeDeviceAudio) devicePillAccent else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                        .clickable(onClick = onToggleDeviceAudio),
                    color = if (includeDeviceAudio) devicePillAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = AppVectorIcons.Music,
                            contentDescription = null,
                            tint = if (includeDeviceAudio) devicePillAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (includeDeviceAudio) {
                                if (deviceAudioCount > 0) "Nhạc máy ($deviceAudioCount)" else "Nhạc máy ✓"
                            } else {
                                "+ Nhạc máy"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            color = if (includeDeviceAudio) devicePillAccent else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .clickable(onClick = onRefresh),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Làm mới",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 2. Compact Search Bar (shown when library has items)
        if (items.size >= 4) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                placeholder = { Text("Tìm kiếm tệp đã tải...", style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Xóa", modifier = Modifier.size(16.dp))
                        }
                    }
                } else null,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
            Spacer(Modifier.height(8.dp))
        }

        // 3. Modern Pill Filter Tabs + Sort Mode Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryPillTab(
                    label = "Tất cả (${items.size})",
                    selected = selectedFilter == null,
                    gradient = listOf(BrandCyan, BrandBlue),
                    onClick = { selectedFilter = null }
                )
                LibraryPillTab(
                    label = "Video ($videoCount)",
                    selected = selectedFilter == SavedMediaKind.VIDEO,
                    gradient = listOf(BrandCyan, BrandBlue),
                    onClick = { selectedFilter = SavedMediaKind.VIDEO }
                )
                LibraryPillTab(
                    label = "Nhạc ($audioCount)",
                    selected = selectedFilter == SavedMediaKind.AUDIO,
                    gradient = listOf(BrandViolet, BrandPink),
                    onClick = { selectedFilter = SavedMediaKind.AUDIO }
                )
                LibraryPillTab(
                    label = "Ảnh ($imageCount)",
                    selected = selectedFilter == SavedMediaKind.IMAGE,
                    gradient = listOf(BrandEmerald, BrandCyan),
                    onClick = { selectedFilter = SavedMediaKind.IMAGE }
                )
            }

            Box {
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .border(
                            width = 1.dp,
                            color = if (sortMode != LibrarySortMode.DATE_DESC) sortAccent else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                        .clickable { showSortMenu = true },
                    color = if (sortMode != LibrarySortMode.DATE_DESC) sortAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = sortMode.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sortMode != LibrarySortMode.DATE_DESC) sortAccent else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = AppVectorIcons.ChevronDown,
                            contentDescription = "Sắp xếp",
                            tint = if (sortMode != LibrarySortMode.DATE_DESC) sortAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false }
                ) {
                    LibrarySortMode.entries.forEach { mode ->
                        val isSelected = sortMode == mode
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isSelected) "✓ ${mode.label}" else mode.label,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) sortAccent else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                sortMode = mode
                                AppPreferences.setLibrarySortMode(context, mode)
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }

        if (filteredItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppVectorIcons.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Text(
                        text = if (searchQuery.isNotBlank()) "Không tìm thấy tệp phù hợp" else "Chưa có tệp nào trong mục này",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            ) {
                items(filteredItems, key = { it.uri.toString() }) { item ->
                    LibraryMediaCard(
                        item = item,
                        sizeLabel = Formatter.formatShortFileSize(context, item.sizeBytes),
                        dateLabel = dateFormat.format(Date(item.dateAddedSeconds * 1000L)),
                        onOpen = { onOpenItem(item, filteredItems) },
                        onOpenExternal = { onOpenExternal(item) },
                        onShare = { onShareItem(item) },
                        onDelete = { onRequestDeleteItem(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryPillTab(
    label: String,
    selected: Boolean,
    gradient: List<Color>,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (selected) Brush.horizontalGradient(gradient)
                else Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface))
            )
            .border(
                width = 1.dp,
                color = if (selected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun LibraryMediaCard(
    item: DownloadedMediaItem,
    sizeLabel: String,
    dateLabel: String,
    onOpen: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }

    val thumb by produceState<Bitmap?>(initialValue = null, key1 = item.uri) {
        value = LibraryThumbnailCache.loadThumbnail(context, item)
    }
    val techInfo by produceState(
        initialValue = MediaTechInfo(durationMs = item.durationMs, qualityTag = null),
        key1 = item.uri
    ) {
        value = LibraryThumbnailCache.resolveTechInfo(context, item)
    }

    val cleanTitle = remember(item.displayName) {
        LibraryThumbnailCache.cleanTrackTitle(item.displayName)
    }
    val durationText = remember(techInfo.durationMs) {
        LibraryThumbnailCache.formatDuration(techInfo.durationMs)
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val qualityTag = techInfo.qualityTag
    val (kindLabel, iconVec, accentColor, badgeColors) = when (item.kind) {
        SavedMediaKind.VIDEO -> Quad("Video", AppVectorIcons.Video, if (isDark) BrandCyan else Color(0xFF0284C7), listOf(BrandCyan, BrandBlue))
        SavedMediaKind.AUDIO -> Quad("Nhạc", AppVectorIcons.Music, if (isDark) BrandPink else Color(0xFFBE185D), listOf(BrandViolet, BrandPink))
        SavedMediaKind.IMAGE -> Quad("Ảnh", AppVectorIcons.Image, if (isDark) BrandEmerald else Color(0xFF047857), listOf(BrandEmerald, BrandAmber))
    }
    val deviceTagColor = if (isDark) BrandViolet else Color(0xFF6D28D9)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Real Thumbnail (with clean fallback badge)
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(badgeColors)),
                contentAlignment = Alignment.Center
            ) {
                val thumbImg = remember(thumb) { thumb?.asImageBitmap() }
                if (thumbImg != null) {
                    Image(
                        bitmap = thumbImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (item.kind == SavedMediaKind.VIDEO) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else {
                    Icon(
                        imageVector = iconVec,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            // Generous Title + Single-Line Metadata
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = cleanTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accentColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = kindLabel,
                            color = accentColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (item.isFromDevice) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = deviceTagColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Trong máy",
                                color = deviceTagColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (!qualityTag.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = qualityTag,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    val metaInfo = if (item.kind == SavedMediaKind.IMAGE) {
                        "$sizeLabel • $dateLabel"
                    } else if (durationText.isNotEmpty()) {
                        "$durationText • $sizeLabel • $dateLabel"
                    } else {
                        "$sizeLabel • $dateLabel"
                    }
                    Text(
                        text = metaInfo,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Clean single overflow menu (keeps card airy & spacious!)
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Tùy chọn",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (item.kind == SavedMediaKind.IMAGE) "Xem ảnh" else "Phát trong app") },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onOpen()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Chia sẻ tệp") },
                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onShare()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Mở bằng ứng dụng ngoài") },
                        leadingIcon = { Icon(AppVectorIcons.OpenExternal, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onOpenExternal()
                        }
                    )
                    if (!item.isFromDevice) {
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Xóa tệp", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RedesignedSettingsTab(
    engineState: EngineState,
    storageSettings: StorageSettings,
    onSelectAutoStorage: () -> Unit,
    onPickCustomFolder: () -> Unit,
    savedDomains: List<String>,
    availableRelease: AppReleaseInfo?,
    isCheckingAppUpdate: Boolean,
    appUpdateMessage: String?,
    isDownloadingApk: Boolean,
    apkDownloadProgress: Float,
    onCheckAppUpdate: () -> Unit,
    onDownloadAppUpdate: (AppReleaseInfo) -> Unit,
    onOpenCookieLogin: (CookiePlatform) -> Unit,
    onClearCookies: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themeMode by AppPreferences.themeMode.collectAsStateWithLifecycle()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val amberAccent = if (isDark) BrandAmber else Color(0xFFB45309)
    val emeraldAccent = if (isDark) BrandEmerald else Color(0xFF047857)
    val cyanAccent = if (isDark) BrandCyan else Color(0xFF0284C7)
    val pinkAccent = if (isDark) BrandPink else Color(0xFFBE185D)
    val violetAccent = if (isDark) BrandViolet else Color(0xFF6D28D9)

    // Accordion expanded states — cleanly collapsed by default (auto-expand App Update if a new release is available!)
    var expandedSection by remember(availableRelease != null) {
        mutableStateOf(if (availableRelease != null) "app_update" else null)
    }

    var isUpdatingYtDlp by remember { mutableStateOf(false) }
    var ytDlpMessage by remember { mutableStateOf<String?>(null) }

    val toggleSection: (String) -> Unit = { key ->
        expandedSection = if (expandedSection == key) null else key
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // GROUP 1: GIAO DIỆN, LƯU TRỮ & TÀI KHOẢN
        SettingsGroupContainer(sectionTitle = "GIAO DIỆN, LƯU TRỮ & TÀI KHOẢN") {
            ExpandableSettingRow(
                icon = AppVectorIcons.SunMoon,
                iconTint = amberAccent,
                title = "Giao diện hiển thị",
                subtitle = "Chế độ: ${themeMode.label}",
                expanded = expandedSection == "theme",
                onToggle = { toggleSection("theme") }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Chọn giao diện Sáng, Tối hoặc tự động đồng bộ theo cài đặt điện thoại:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            SettingsChoicePill(
                                label = mode.label,
                                selected = themeMode == mode,
                                accent = amberAccent,
                                onClick = { AppPreferences.setThemeMode(context, mode) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 14.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            val storageSummary = if (storageSettings.mode == StorageMode.CUSTOM && !storageSettings.customDisplayPath.isNullOrBlank()) {
                storageSettings.customDisplayPath
            } else {
                "Download/Download All (Videos / Musics / Images)"
            }

            ExpandableSettingRow(
                icon = AppVectorIcons.Folder,
                iconTint = emeraldAccent,
                title = "Nơi lưu tệp tải về",
                subtitle = storageSummary,
                expanded = expandedSection == "storage",
                onToggle = { toggleSection("storage") }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingsChoicePill(
                            label = "Tự động (Mặc định)",
                            selected = storageSettings.mode == StorageMode.AUTO,
                            accent = emeraldAccent,
                            onClick = onSelectAutoStorage,
                            modifier = Modifier.weight(1f)
                        )
                        SettingsChoicePill(
                            label = "Thư mục tùy chọn",
                            selected = storageSettings.mode == StorageMode.CUSTOM,
                            accent = emeraldAccent,
                            onClick = onPickCustomFolder,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = if (storageSettings.mode == StorageMode.CUSTOM && !storageSettings.customDisplayPath.isNullOrBlank()) {
                            "Tất cả tệp sẽ lưu tại: ${storageSettings.customDisplayPath}"
                        } else {
                            "Lưu trong Download/Download All:\n• Video → Videos • Nhạc → Musics • Ảnh → Images"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onPickCustomFolder,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (storageSettings.mode == StorageMode.CUSTOM) "Đổi thư mục lưu..." else "Chọn thư mục lưu...")
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 14.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            val cookieSummary = if (savedDomains.isEmpty()) {
                "Chưa lưu • Đăng nhập để tải bài riêng tư"
            } else {
                "Đã lưu: ${savedDomains.joinToString(", ")}"
            }

            ExpandableSettingRow(
                icon = AppVectorIcons.Key,
                iconTint = pinkAccent,
                title = "Quản lý Cookie đăng nhập",
                subtitle = cookieSummary,
                badgeText = if (savedDomains.isNotEmpty()) "${savedDomains.size}" else null,
                badgeColor = emeraldAccent,
                expanded = expandedSection == "cookies",
                onToggle = { toggleSection("cookies") }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Chọn nền tảng để đăng nhập 1 lần (Cookie chỉ lưu cục bộ trên điện thoại của bạn):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Crisp 2-column grid with official vector brand logos!
                    val rows = CookieStorage.platforms.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { platform ->
                                    val brand = matchDetectedPlatform(platform.name)
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                            .clickable { onOpenCookieLogin(platform) },
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (brand != null) {
                                                OfficialPlatformIcon(platform = brand, size = 22.dp)
                                                Spacer(Modifier.width(8.dp))
                                            }
                                            Text(
                                                text = platform.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (savedDomains.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onClearCookies,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Xóa toàn bộ Cookie đã lưu")
                        }
                    }
                }
            }
        }

        // GROUP 2: HỆ THỐNG & CẬP NHẬT
        SettingsGroupContainer(sectionTitle = "HỆ THỐNG & CẬP NHẬT") {
            val appUpdateSub = availableRelease?.let { "Có bản mới ${it.tagName} • Bấm để cài đặt" }
                ?: "Phiên bản hiện tại: v${BuildConfig.VERSION_NAME}"

            ExpandableSettingRow(
                icon = AppVectorIcons.Update,
                iconTint = cyanAccent,
                title = "Cập nhật ứng dụng",
                subtitle = appUpdateSub,
                badgeText = availableRelease?.tagName,
                badgeColor = cyanAccent,
                expanded = expandedSection == "app_update",
                onToggle = { toggleSection("app_update") }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Tự động kiểm tra và tải trực tiếp bản cài đặt mới nhất từ máy chủ phát hành.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = !isCheckingAppUpdate && !isDownloadingApk,
                            onClick = onCheckAppUpdate,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isCheckingAppUpdate) "Đang kiểm tra..." else "Kiểm tra bản mới")
                        }
                        availableRelease?.let { rel ->
                            Button(
                                enabled = !isDownloadingApk,
                                onClick = { onDownloadAppUpdate(rel) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isDownloadingApk) "Đang tải..." else "Tải ${rel.tagName}")
                            }
                        }
                    }
                    if (isCheckingAppUpdate) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(CircleShape))
                    }
                    if (isDownloadingApk) {
                        LinearProgressIndicator(
                            progress = { apkDownloadProgress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                        )
                    }
                    appUpdateMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 14.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            val currentYtVer = (engineState as? EngineState.Ready)?.ytDlpVersion ?: "Chưa sẵn sàng"
            ExpandableSettingRow(
                icon = AppVectorIcons.Download,
                iconTint = violetAccent,
                title = "Cập nhật lõi tải (yt-dlp)",
                subtitle = "Phiên bản lõi: $currentYtVer",
                expanded = expandedSection == "ytdlp_update",
                onToggle = { toggleSection("ytdlp_update") }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Ứng dụng sẽ tự động cập nhật lõi tải bản Ổn định mới nhất nếu quá trình tải gặp lỗi. Bạn cũng có thể cập nhật thủ công tại đây:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            enabled = !isUpdatingYtDlp,
                            onClick = {
                                isUpdatingYtDlp = true
                                ytDlpMessage = "Đang cập nhật bản Ổn định..."
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val status = YoutubeDL.getInstance().updateYoutubeDL(
                                                context.applicationContext,
                                                YoutubeDL.UpdateChannel._STABLE
                                            )
                                            val ver = YoutubeDL.getInstance().version(context.applicationContext) ?: "unknown"
                                            DownloadAllApp.updateVersion(ver)
                                            "Hoàn tất: ${status?.name ?: "OK"} (v$ver)"
                                        }.getOrElse { err ->
                                            val msg = err.message.orEmpty()
                                            if (msg.contains("403") || msg.contains("failed to update", ignoreCase = true)) {
                                                "Máy chủ cập nhật đang giới hạn tốc độ tạm thời trên mạng này. Hãy thử lại sau ít phút hoặc chuyển sang 4G/5G."
                                            } else {
                                                "Lỗi cập nhật: $msg"
                                            }
                                        }
                                    }
                                    ytDlpMessage = result
                                    isUpdatingYtDlp = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Bản Ổn định")
                        }

                        OutlinedButton(
                            enabled = !isUpdatingYtDlp,
                            onClick = {
                                isUpdatingYtDlp = true
                                ytDlpMessage = "Đang cập nhật bản Nightly..."
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val status = YoutubeDL.getInstance().updateYoutubeDL(
                                                context.applicationContext,
                                                YoutubeDL.UpdateChannel._NIGHTLY
                                            )
                                            val ver = YoutubeDL.getInstance().version(context.applicationContext) ?: "unknown"
                                            DownloadAllApp.updateVersion(ver)
                                            "Hoàn tất: ${status?.name ?: "OK"} (v$ver)"
                                        }.getOrElse { err ->
                                            val msg = err.message.orEmpty()
                                            if (msg.contains("403") || msg.contains("failed to update", ignoreCase = true)) {
                                                "Máy chủ cập nhật đang giới hạn tốc độ tạm thời trên mạng này. Hãy thử lại sau ít phút hoặc chuyển sang 4G/5G."
                                            } else {
                                                "Lỗi cập nhật: $msg"
                                            }
                                        }
                                    }
                                    ytDlpMessage = result
                                    isUpdatingYtDlp = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Bản Nightly")
                        }
                    }
                    if (isUpdatingYtDlp) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(CircleShape))
                    }
                    ytDlpMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // GROUP 3: THÔNG TIN ỨNG DỤNG (Author: CD + Feature Highlights)
        SettingsGroupContainer(sectionTitle = "THÔNG TIN ỨNG DỤNG") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppLogoBadge(modifier = Modifier.size(44.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Download All",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Tác giả:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BrandViolet.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "CD",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = BrandViolet,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Tính năng nổi bật",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val highlights = listOf(
                        "Tải Video (lên đến 4K), Nhạc gốc & chọn từng Ảnh từ YouTube, TikTok (HD không logo), Facebook, Instagram, X, Threads và 1.000+ trang web.",
                        "Tự động nhận diện đúng loại nội dung (Video / Nhạc / Ảnh) và xem trước thumbnail ngay khi chia sẻ link từ ứng dụng khác.",
                        "Trình phát Video hỗ trợ cửa sổ PiP nổi kéo thả tự do & trình phát Nhạc nền chuẩn hệ thống (màn hình khóa, Bluetooth, tốc độ 0.25x–3x, hẹn giờ tắt).",
                        "Hoạt động 100% trực tiếp trên điện thoại, siêu nhẹ ~19 MB, không quảng cáo và lưu Cookie hoàn toàn cục bộ."
                    )
                    highlights.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                color = BrandCyan,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupContainer(
    sectionTitle: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = sectionTitle,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun ExpandableSettingRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    badgeText: String? = null,
    badgeColor: Color = BrandCyan,
    expanded: Boolean,
    onToggle: () -> Unit,
    expandedContent: @Composable () -> Unit
) {
    val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(iconTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = badgeColor.copy(alpha = 0.18f),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Icon(
                imageVector = AppVectorIcons.ChevronDown,
                contentDescription = if (expanded) "Thu gọn" else "Mở rộng",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                expandedContent()
            }
        }
    }
}

@Composable
private fun SettingsChoicePill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(11.dp)
            )
            .clickable(onClick = onClick),
        color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

private fun matchDetectedPlatform(name: String): DetectedPlatform? {
    val lower = name.lowercase()
    return when {
        lower.contains("youtube") -> DetectedPlatform.YOUTUBE
        lower.contains("tiktok") -> DetectedPlatform.TIKTOK
        lower.contains("facebook") -> DetectedPlatform.FACEBOOK
        lower.contains("instagram") -> DetectedPlatform.INSTAGRAM
        lower.contains("threads") -> DetectedPlatform.THREADS
        lower.contains("x") || lower.contains("twitter") -> DetectedPlatform.X
        else -> null
    }
}
