package com.congdu.downloadall.ui

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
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
import com.congdu.downloadall.BuildConfig
import com.congdu.downloadall.DownloadAllApp
import com.congdu.downloadall.EngineState
import com.congdu.downloadall.MainActivity
import com.congdu.downloadall.PipVideoBridge
import com.congdu.downloadall.SharedLinkEvent
import com.congdu.downloadall.data.ApkInstallOutcome
import com.congdu.downloadall.data.AppPreferences
import com.congdu.downloadall.data.AppReleaseInfo
import com.congdu.downloadall.data.AppUpdateResult
import com.congdu.downloadall.data.AppUpdater
import com.congdu.downloadall.data.AudioFormat
import com.congdu.downloadall.data.CookiePlatform
import com.congdu.downloadall.data.CookieStorage
import com.congdu.downloadall.data.DownloadRequestConfig
import com.congdu.downloadall.data.DownloadTaskState
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.data.LibraryThumbnailCache
import com.congdu.downloadall.data.LinkPreviewFetcher
import com.congdu.downloadall.data.LinkPreviewInfo
import com.congdu.downloadall.data.MediaExporter
import com.congdu.downloadall.data.MediaSearchEngine
import com.congdu.downloadall.data.MediaSearchResult
import com.congdu.downloadall.data.MediaType
import com.congdu.downloadall.data.SavedMediaKind
import com.congdu.downloadall.data.SearchPageCursor
import com.congdu.downloadall.data.SearchSource
import com.congdu.downloadall.data.StorageMode
import com.congdu.downloadall.data.StorageSettings
import com.congdu.downloadall.data.VideoQuality
import com.congdu.downloadall.service.DownloadService
import com.congdu.downloadall.service.DownloadStateHolder
import com.congdu.downloadall.service.MusicPlayerController
import com.congdu.downloadall.ui.theme.BrandAmber
import com.congdu.downloadall.ui.theme.BrandBlue
import com.congdu.downloadall.ui.theme.BrandCyan
import com.congdu.downloadall.ui.theme.BrandEmerald
import com.congdu.downloadall.ui.theme.BrandPink
import com.congdu.downloadall.ui.theme.BrandViolet
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    incomingEvent: SharedLinkEvent?,
    onConsumeIncomingEvent: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val rootKeyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var urlInput by remember { mutableStateOf("") }
    var wasFromExternalShare by remember { mutableStateOf(false) }
    var mediaType by remember { mutableStateOf(MediaType.VIDEO) }
    var videoQuality by remember { mutableStateOf(VideoQuality.BEST) }
    var audioFormat by remember { mutableStateOf(AudioFormat.ORIGINAL) }
    var downloadPlaylist by remember { mutableStateOf(false) }
    var fastMode by remember { mutableStateOf(true) }
    var useCookies by remember { mutableStateOf(true) }

    // Link preview & multi-photo picker state
    var linkPreview by remember { mutableStateOf<LinkPreviewInfo?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }
    var selectedImageUrls by remember { mutableStateOf<Set<String>>(emptySet()) }

    val engineState by DownloadAllApp.engineState.collectAsStateWithLifecycle()
    val libraryRefreshSignal by DownloadStateHolder.libraryRefreshSignal.collectAsStateWithLifecycle()
    val isInSystemPip by PipVideoBridge.isInSystemPip.collectAsStateWithLifecycle()

    var libraryItems by remember { mutableStateOf<List<DownloadedMediaItem>>(emptyList()) }
    var includeDeviceAudio by remember {
        mutableStateOf(
            AppPreferences.isIncludeDeviceAudioEnabled(context) &&
                MediaExporter.hasDeviceAudioPermission(context)
        )
    }
    var itemPendingDelete by remember { mutableStateOf<DownloadedMediaItem?>(null) }
    var activePlayerSession by remember { mutableStateOf<Pair<List<DownloadedMediaItem>, Int>?>(null) }
    var showFullMusicPlayer by remember { mutableStateOf(false) }

    var storageSettings by remember { mutableStateOf(AppPreferences.getStorageSettings(context)) }
    var savedCookieDomains by remember { mutableStateOf(CookieStorage.getSavedDomains(context)) }
    var activeCookiePlatform by remember { mutableStateOf<CookiePlatform?>(null) }
    var pendingOnlineDownload by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedOnlineQualityIdx by remember { mutableIntStateOf(0) }

    // App update state
    var availableRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var showStartupUpdateDialog by remember { mutableStateOf(false) }
    var isCheckingAppUpdate by remember { mutableStateOf(false) }
    var appUpdateMessage by remember { mutableStateOf<String?>(null) }
    var isDownloadingApk by remember { mutableStateOf(false) }
    var apkDownloadProgress by remember { mutableFloatStateOf(0f) }

    // Audio storage permission launcher for loading existing music on device
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            AppPreferences.setIncludeDeviceAudioEnabled(context, true)
            includeDeviceAudio = true
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    MediaExporter.loadDownloadedItems(context, includeDeviceAudio = true)
                }
                libraryItems = loaded
                val devCount = loaded.count { it.isFromDevice }
                Toast.makeText(
                    context,
                    if (devCount > 0) "Đã nạp thêm $devCount bài nhạc có sẵn trong máy" else "Không tìm thấy thêm bài nhạc nào trong máy",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            Toast.makeText(
                context,
                "Cần cấp quyền truy cập Âm thanh để nạp nhạc có sẵn trong máy",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // SAF Folder picker launcher
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            storageSettings = AppPreferences.setCustomFolder(context, treeUri)
            Toast.makeText(context, "Đã chọn: ${storageSettings.customDisplayPath}", Toast.LENGTH_SHORT).show()
            scope.launch {
                libraryItems = withContext(Dispatchers.IO) {
                    MediaExporter.loadDownloadedItems(context, includeDeviceAudio = includeDeviceAudio)
                }
            }
        }
    }

    // Auto-check on startup and notify user via Popup Dialog when a newer release exists!
    LaunchedEffect(Unit) {
        val result = AppUpdater.checkForUpdate()
        if (result is AppUpdateResult.UpdateAvailable) {
            availableRelease = result.release
            showStartupUpdateDialog = true
        }
    }

    // Prevent soft keyboard from popping back up when opening/closing the full Music Player or switching tabs!
    LaunchedEffect(showFullMusicPlayer, selectedTab) {
        focusManager.clearFocus(force = true)
        rootKeyboardController?.hide()
    }

    // Consume external Share Sheet intent
    LaunchedEffect(incomingEvent?.id) {
        if (incomingEvent != null && incomingEvent.url.isNotBlank()) {
            urlInput = incomingEvent.url
            wasFromExternalShare = incomingEvent.fromExternalShare
            selectedTab = 0
            onConsumeIncomingEvent()
        }
    }

    // Debounced auto-preview fetcher (source + title + thumbnail + auto-select Video/Audio/Image tab!)
    LaunchedEffect(urlInput) {
        val cleaned = MainActivity.extractFirstUrl(urlInput)
        if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
            linkPreview = null
            selectedImageUrls = emptySet()
            isLoadingPreview = false
            return@LaunchedEffect
        }
        if (linkPreview?.url == cleaned) return@LaunchedEffect

        isLoadingPreview = true
        delay(300)
        val fetched = LinkPreviewFetcher.fetchPreview(context, cleaned)
        linkPreview = fetched
        selectedImageUrls = fetched?.galleryImageUrls?.toSet().orEmpty()
        // Automatically switch to the recommended tab (e.g., TikTok photo slideshow -> Image tab!)
        if (fetched != null) {
            mediaType = fetched.suggestedMediaType
        }
        isLoadingPreview = false
    }

    LaunchedEffect(selectedTab, libraryRefreshSignal, includeDeviceAudio) {
        if (selectedTab == 2 || libraryRefreshSignal > 0L) {
            libraryItems = withContext(Dispatchers.IO) {
                MediaExporter.loadDownloadedItems(context, includeDeviceAudio = includeDeviceAudio)
            }
        }
    }

    val downloadOnlineMedia: (String, String?, MediaType, AudioFormat, VideoQuality) -> Unit = { sourceUrl, title, mType, aFmt, vQual ->
        DownloadService.start(
            context,
            DownloadRequestConfig(
                url = sourceUrl,
                mediaType = mType,
                videoQuality = vQual,
                audioFormat = aFmt,
                downloadPlaylist = false,
                useAria2c = fastMode,
                useCookies = useCookies
            )
        )
        val kindText = if (mType == MediaType.AUDIO) "nhạc" else "video (${vQual.label})"
        val label = title?.take(36)?.let { " \"$it\"" } ?: ""
        Toast.makeText(context, "Đang tải $kindText$label về máy...", Toast.LENGTH_SHORT).show()
    }

    // Online Music Download Quality Confirmation Dialog (for YouTube Music tab & Full Player)
    pendingOnlineDownload?.let { (dlUrl, dlTitle) ->
        val isDarkDialog = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val accentPink = if (isDarkDialog) BrandPink else Color(0xFFBE185D)
        val accentCyan = if (isDarkDialog) BrandCyan else Color(0xFF0284C7)
        val qualityOptions = listOf(
            Triple("Nhạc gốc cao nhất (Opus ~160k / 256k)", "Chất lượng âm thanh tốt nhất từ YouTube, siêu nhẹ", true),
            Triple("Nhạc M4A chuẩn (AAC 128k)", "Tương thích mọi điện thoại, loa & đầu xe hơi", true),
            Triple("Video Full HD (1080p MP4)", "Tải cả hình ảnh MV sắc nét kèm âm thanh", false),
            Triple("Video HD (720p MP4)", "Tải MV dung lượng gọn nhẹ, xem mượt", false)
        )
        AlertDialog(
            onDismissRequest = { pendingOnlineDownload = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Chọn chất lượng tải về", fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = dlTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    qualityOptions.forEachIndexed { idx, (label, sub, isAudioOpt) ->
                        val isSelected = selectedOnlineQualityIdx == idx
                        val optAccent = if (isAudioOpt) accentPink else accentCyan
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) optAccent else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { selectedOnlineQualityIdx = idx },
                            color = if (isSelected) optAccent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .border(
                                            width = 2.dp,
                                            color = if (isSelected) optAccent else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(optAccent)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isSelected) optAccent else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = sub,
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
                Button(
                    onClick = {
                        when (selectedOnlineQualityIdx) {
                            0 -> downloadOnlineMedia(dlUrl, dlTitle, MediaType.AUDIO, AudioFormat.ORIGINAL, VideoQuality.BEST)
                            1 -> downloadOnlineMedia(dlUrl, dlTitle, MediaType.AUDIO, AudioFormat.M4A, VideoQuality.BEST)
                            2 -> downloadOnlineMedia(dlUrl, dlTitle, MediaType.VIDEO, AudioFormat.ORIGINAL, VideoQuality.Q1080)
                            else -> downloadOnlineMedia(dlUrl, dlTitle, MediaType.VIDEO, AudioFormat.ORIGINAL, VideoQuality.Q720)
                        }
                        pendingOnlineDownload = null
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Tải xuống", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOnlineDownload = null }) {
                    Text("Hủy")
                }
            }
        )
    }

    // Delete Confirmation Dialog
    itemPendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { itemPendingDelete = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Xác nhận xóa tệp?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Bạn có chắc chắn muốn xóa vĩnh viễn tệp này khỏi điện thoại không?\n\n${item.displayName}",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = item
                        itemPendingDelete = null
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) {
                                MediaExporter.deleteItem(context, target)
                            }
                            if (deleted) {
                                LibraryThumbnailCache.evict(target.uri.toString())
                                libraryItems = libraryItems.filterNot { it.uri == target.uri }
                                Toast.makeText(context, "Đã xóa tệp", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Không thể xóa tệp này", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Xóa")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemPendingDelete = null }) {
                    Text("Hủy")
                }
            }
        )
    }

    val openExternalApp: (DownloadedMediaItem) -> Unit = { item ->
        val intent = if (item.isOnlineStream) {
            Intent(Intent.ACTION_VIEW, item.uri)
        } else {
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(item.uri, item.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Mở bằng")) }
            .onFailure {
                Toast.makeText(context, "Không tìm thấy ứng dụng để mở tệp này", Toast.LENGTH_SHORT).show()
            }
    }

    val shareMediaItem: (DownloadedMediaItem) -> Unit = { item ->
        val intent = if (item.isOnlineStream) {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, item.displayName)
                putExtra(Intent.EXTRA_TEXT, "${item.displayName}\n${item.onlineSourceUrl}")
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType
                putExtra(Intent.EXTRA_STREAM, item.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, if (item.isOnlineStream) "Chia sẻ bài hát" else "Chia sẻ tệp"))
    }

    val openInAppPlayer: (DownloadedMediaItem, List<DownloadedMediaItem>) -> Unit = { clicked, sourceList ->
        val sameKindList = sourceList.filter { it.kind == clicked.kind }
        val idx = sameKindList.indexOfFirst { it.uri == clicked.uri }.coerceAtLeast(0)
        if (sameKindList.isNotEmpty()) {
            if (clicked.kind == SavedMediaKind.AUDIO) {
                MusicPlayerController.playPlaylist(context, sameKindList, idx)
                showFullMusicPlayer = true
            } else {
                if (clicked.kind == SavedMediaKind.VIDEO) {
                    MusicPlayerController.pauseIfPlaying(context)
                }
                activePlayerSession = sameKindList to idx
            }
        }
    }

    val triggerApkInstall: (AppReleaseInfo) -> Unit = { release ->
        if (!isDownloadingApk) {
            isDownloadingApk = true
            apkDownloadProgress = 0f
            appUpdateMessage = "Đang tải ${release.apkName}..."
            scope.launch {
                val res = AppUpdater.downloadAndInstallApk(context, release) { pct ->
                    apkDownloadProgress = pct
                }
                isDownloadingApk = false
                res.onSuccess { outcome ->
                    appUpdateMessage = when (outcome) {
                        ApkInstallOutcome.INSTALLER_OPENED -> "Đã tải xong! Chọn Cài đặt để cập nhật."
                        ApkInstallOutcome.NEED_INSTALL_PERMISSION -> "Hãy bật quyền \"Cho phép từ nguồn này\", sau đó quay lại bấm Tải lần nữa."
                    }
                    if (outcome == ApkInstallOutcome.INSTALLER_OPENED) {
                        showStartupUpdateDialog = false
                    }
                    if (outcome == ApkInstallOutcome.NEED_INSTALL_PERMISSION) {
                        Toast.makeText(context, "Vui lòng cấp quyền cài đặt ứng dụng", Toast.LENGTH_LONG).show()
                    }
                }.onFailure { err ->
                    appUpdateMessage = "Lỗi tải APK: ${err.message}"
                    Toast.makeText(context, "Lỗi tải bản cập nhật", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Startup Update Available Popup Dialog
    if (showStartupUpdateDialog && availableRelease != null) {
        val rel = availableRelease!!
        AlertDialog(
            onDismissRequest = { if (!isDownloadingApk) showStartupUpdateDialog = false },
            icon = {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(BrandCyan, BrandBlue, BrandViolet))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppVectorIcons.Update,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            },
            title = {
                Text("Có bản cập nhật mới ${rel.tagName}!", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val sizeNote = if (rel.apkSizeBytes > 0L) {
                        " (${Formatter.formatShortFileSize(context, rel.apkSizeBytes)})"
                    } else ""
                    Text(
                        text = "Phiên bản hiện tại: v${BuildConfig.VERSION_NAME}\nPhiên bản mới nhất: ${rel.tagName}$sizeNote\n\nCập nhật ngay để nhận các cải tiến giao diện, tính năng mới và sửa lỗi ổn định hơn.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (isDownloadingApk) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { apkDownloadProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text(
                                text = "Đang tải APK (${(apkDownloadProgress * 100).toInt()}%)...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else if (!appUpdateMessage.isNullOrBlank()) {
                        Text(
                            text = appUpdateMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDownloadingApk,
                    onClick = { triggerApkInstall(rel) }
                ) {
                    Text(if (isDownloadingApk) "Đang tải..." else "Cập nhật ngay")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDownloadingApk,
                    onClick = { showStartupUpdateDialog = false }
                ) {
                    Text("Để sau")
                }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Keep Scaffold hidden while in System PiP WITHOUT moving InAppMediaPlayerOverlay's Compose tree slot
        // (so MediaPlayer NEVER restarts when entering/exiting System PiP!)
        if (!isInSystemPip) {
            Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppLogoBadge(modifier = Modifier.size(36.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Download All", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    ) {
                                        Text(
                                            text = "v${BuildConfig.VERSION_NAME}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val (dotColor, statusText) = when (engineState) {
                                        is EngineState.Initializing -> Color(0xFFF59E0B) to "Đang khởi tạo... • CD"
                                        is EngineState.Ready -> BrandEmerald to "Sẵn sàng • CD"
                                        is EngineState.Error -> MaterialTheme.colorScheme.error to "Lỗi khởi tạo • CD"
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    MusicMiniPlayerHost(
                        showFullMusicPlayer = showFullMusicPlayer,
                        onExpand = { showFullMusicPlayer = true },
                        onClose = { showFullMusicPlayer = false }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(AppVectorIcons.Download, contentDescription = null) },
                            label = { Text("Tải về", maxLines = 1, softWrap = false) }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(AppVectorIcons.Music, contentDescription = null) },
                            label = { Text("Nghe nhạc", maxLines = 1, softWrap = false) }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(AppVectorIcons.Folder, contentDescription = null) },
                            label = {
                                val countSuffix = if (libraryItems.isNotEmpty()) " (${libraryItems.size})" else ""
                                Text("Đã tải$countSuffix", maxLines = 1, softWrap = false)
                            }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                            label = { Text(if (availableRelease != null) "Cài đặt •" else "Cài đặt", maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                AnimatedVisibility(
                    visible = availableRelease != null && selectedTab != 3,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    availableRelease?.let { rel ->
                        UpdateBanner(
                            release = rel,
                            isDownloading = isDownloadingApk,
                            progress = apkDownloadProgress,
                            onUpdateClick = { triggerApkInstall(rel) }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        0 -> DownloadTab(
                            urlInput = urlInput,
                            onUrlChange = {
                                urlInput = it
                                if (it.isBlank()) {
                                    wasFromExternalShare = false
                                    linkPreview = null
                                    selectedImageUrls = emptySet()
                                }
                            },
                            wasFromExternalShare = wasFromExternalShare,
                            linkPreview = linkPreview,
                            isLoadingPreview = isLoadingPreview,
                            selectedImageUrls = selectedImageUrls,
                            onToggleImageUrl = { imgUrl ->
                                selectedImageUrls = if (imgUrl in selectedImageUrls) {
                                    selectedImageUrls - imgUrl
                                } else {
                                    selectedImageUrls + imgUrl
                                }
                            },
                            onSelectAllImages = {
                                selectedImageUrls = linkPreview?.galleryImageUrls?.toSet().orEmpty()
                            },
                            onClearSelectedImages = {
                                selectedImageUrls = emptySet()
                            },
                            mediaType = mediaType,
                            onMediaTypeChange = { mediaType = it },
                            videoQuality = videoQuality,
                            onVideoQualityChange = { videoQuality = it },
                            audioFormat = audioFormat,
                            onAudioFormatChange = { audioFormat = it },
                            downloadPlaylist = downloadPlaylist,
                            onDownloadPlaylistChange = { downloadPlaylist = it },
                            fastMode = fastMode,
                            onFastModeChange = { fastMode = it },
                            useCookies = useCookies,
                            onUseCookiesChange = { useCookies = it },
                            hasCookies = savedCookieDomains.isNotEmpty(),
                            storageSettings = storageSettings,
                            engineState = engineState,
                            onStartDownload = {
                                val cleaned = MainActivity.extractFirstUrl(urlInput)
                                if (cleaned.isBlank() || (!cleaned.startsWith("http://") && !cleaned.startsWith("https://"))) {
                                    Toast.makeText(context, "Vui lòng dán liên kết hợp lệ (http/https)", Toast.LENGTH_SHORT).show()
                                } else {
                                    val orderedSelectedImages = if (mediaType == MediaType.IMAGE) {
                                        val allGallery = linkPreview?.galleryImageUrls.orEmpty()
                                        if (allGallery.isNotEmpty()) {
                                            allGallery.filter { it in selectedImageUrls }
                                        } else {
                                            emptyList()
                                        }
                                    } else {
                                        emptyList()
                                    }

                                    if (mediaType == MediaType.IMAGE &&
                                        !linkPreview?.galleryImageUrls.isNullOrEmpty() &&
                                        orderedSelectedImages.isEmpty()
                                    ) {
                                        Toast.makeText(context, "Hãy chọn ít nhất 1 ảnh muốn tải", Toast.LENGTH_SHORT).show()
                                    } else {
                                        urlInput = cleaned
                                        DownloadService.start(
                                            context,
                                            DownloadRequestConfig(
                                                url = cleaned,
                                                mediaType = mediaType,
                                                videoQuality = videoQuality,
                                                audioFormat = audioFormat,
                                                downloadPlaylist = downloadPlaylist,
                                                useAria2c = fastMode,
                                                useCookies = useCookies,
                                                selectedImageUrls = orderedSelectedImages
                                            )
                                        )
                                    }
                                }
                            },
                            onCancelDownload = { DownloadService.cancel(context) },
                            onOpenLibrary = { selectedTab = 2 },
                            onPlayLatestDownloaded = {
                                scope.launch {
                                    val fresh = withContext(Dispatchers.IO) {
                                        MediaExporter.loadDownloadedItems(context, includeDeviceAudio = includeDeviceAudio)
                                    }
                                    libraryItems = fresh
                                    val newest = fresh.firstOrNull { !it.isFromDevice } ?: fresh.firstOrNull()
                                    if (newest != null) {
                                        openInAppPlayer(newest, fresh)
                                    } else {
                                        selectedTab = 2
                                    }
                                }
                            },
                            onOpenSettings = { selectedTab = 3 },
                            onRetryEngineInit = {
                                (context.applicationContext as? DownloadAllApp)?.initEngineAsync(context.applicationContext)
                            }
                        )

                        1 -> YouTubeMusicTab(
                            engineState = engineState,
                            onPlayOnlineQueue = { tracks, startIdx ->
                                val queue = tracks.map { it.toOnlineMusicTrack() }
                                if (queue.isNotEmpty()) {
                                    MusicPlayerController.playPlaylist(context, queue, startIdx.coerceIn(0, queue.lastIndex))
                                    showFullMusicPlayer = true
                                }
                            },
                            onDownloadTrackAudio = { track ->
                                pendingOnlineDownload = track.videoUrl to track.title
                            }
                        )

                        2 -> RedesignedLibraryTab(
                            items = libraryItems,
                            storageSettings = storageSettings,
                            includeDeviceAudio = includeDeviceAudio,
                            onToggleDeviceAudio = {
                                if (includeDeviceAudio) {
                                    AppPreferences.setIncludeDeviceAudioEnabled(context, false)
                                    includeDeviceAudio = false
                                    scope.launch {
                                        libraryItems = withContext(Dispatchers.IO) {
                                            MediaExporter.loadDownloadedItems(context, includeDeviceAudio = false)
                                        }
                                    }
                                    Toast.makeText(context, "Đã ẩn nhạc có sẵn trong máy", Toast.LENGTH_SHORT).show()
                                } else if (MediaExporter.hasDeviceAudioPermission(context)) {
                                    AppPreferences.setIncludeDeviceAudioEnabled(context, true)
                                    includeDeviceAudio = true
                                    scope.launch {
                                        val loaded = withContext(Dispatchers.IO) {
                                            MediaExporter.loadDownloadedItems(context, includeDeviceAudio = true)
                                        }
                                        libraryItems = loaded
                                        val devCount = loaded.count { it.isFromDevice }
                                        Toast.makeText(
                                            context,
                                            if (devCount > 0) "Đã nạp thêm $devCount bài nhạc có sẵn trong máy" else "Không tìm thấy thêm bài nhạc nào trong máy",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                } else {
                                    val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        Manifest.permission.READ_MEDIA_AUDIO
                                    } else {
                                        Manifest.permission.READ_EXTERNAL_STORAGE
                                    }
                                    audioPermissionLauncher.launch(perm)
                                }
                            },
                            onRefresh = {
                                scope.launch {
                                    libraryItems = withContext(Dispatchers.IO) {
                                        MediaExporter.loadDownloadedItems(context, includeDeviceAudio = includeDeviceAudio)
                                    }
                                }
                            },
                            onOpenItem = { item, orderedList -> openInAppPlayer(item, orderedList) },
                            onOpenExternal = { item -> openExternalApp(item) },
                            onShareItem = { item -> shareMediaItem(item) },
                            onRequestDeleteItem = { item -> itemPendingDelete = item }
                        )

                        3 -> RedesignedSettingsTab(
                            engineState = engineState,
                            storageSettings = storageSettings,
                            onSelectAutoStorage = {
                                AppPreferences.setAutoStorage(context)
                                storageSettings = AppPreferences.getStorageSettings(context)
                                Toast.makeText(context, "Đã chuyển sang lưu tự động theo loại tệp", Toast.LENGTH_SHORT).show()
                            },
                            onPickCustomFolder = {
                                runCatching { folderPickerLauncher.launch(null) }
                                    .onFailure {
                                        Toast.makeText(context, "Không thể mở trình chọn thư mục", Toast.LENGTH_SHORT).show()
                                    }
                            },
                            savedDomains = savedCookieDomains,
                            availableRelease = availableRelease,
                            isCheckingAppUpdate = isCheckingAppUpdate,
                            appUpdateMessage = appUpdateMessage,
                            isDownloadingApk = isDownloadingApk,
                            apkDownloadProgress = apkDownloadProgress,
                            onCheckAppUpdate = {
                                isCheckingAppUpdate = true
                                appUpdateMessage = "Đang kiểm tra phiên bản mới..."
                                scope.launch {
                                    when (val res = AppUpdater.checkForUpdate()) {
                                        is AppUpdateResult.UpdateAvailable -> {
                                            availableRelease = res.release
                                            val sizeLabel = if (res.release.apkSizeBytes > 0L) {
                                                " (${Formatter.formatShortFileSize(context, res.release.apkSizeBytes)})"
                                            } else ""
                                            appUpdateMessage = "Có bản mới ${res.release.tagName}$sizeLabel"
                                        }
                                        is AppUpdateResult.UpToDate -> {
                                            availableRelease = null
                                            appUpdateMessage = "Bạn đang dùng phiên bản mới nhất (v${res.currentVersion})"
                                        }
                                        is AppUpdateResult.Error -> {
                                            appUpdateMessage = res.message
                                        }
                                    }
                                    isCheckingAppUpdate = false
                                }
                            },
                            onDownloadAppUpdate = { release -> triggerApkInstall(release) },
                            onOpenCookieLogin = { activeCookiePlatform = it },
                            onClearCookies = {
                                CookieStorage.clearCookies(context)
                                savedCookieDomains = emptyList()
                                Toast.makeText(context, "Đã xóa toàn bộ Cookie", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
        }

        // Full-screen Real Music Player (backed by MusicPlaybackService + AudioFocus + MediaSession)
        if (!isInSystemPip && showFullMusicPlayer) {
            FullMusicPlayerHost(
                onMinimize = { showFullMusicPlayer = false },
                onShare = shareMediaItem,
                onOpenExternal = openExternalApp,
                onDownloadOnlineTrack = { track ->
                    track.onlineSourceUrl?.let { url ->
                        pendingOnlineDownload = url to track.displayName
                    }
                }
            )
        }

        // Full-screen in-Activity Media Player (Video / Zoomable Photo) — always in the SAME tree position!
        activePlayerSession?.let { (playlist, startIdx) ->
            InAppMediaPlayerOverlay(
                playlist = playlist,
                initialIndex = startIdx,
                onShare = shareMediaItem,
                onOpenExternal = openExternalApp,
                onDismiss = { activePlayerSession = null }
            )
        }

        // Full-screen in-Activity WebView overlay for Cookie Login
        if (!isInSystemPip) {
            activeCookiePlatform?.let { platform ->
                CookieLoginOverlay(
                    platform = platform,
                    onSaveCookies = { currentUrl ->
                        val count = CookieStorage.saveCookiesFromWebView(context, platform, currentUrl)
                        savedCookieDomains = CookieStorage.getSavedDomains(context)
                        activeCookiePlatform = null
                        Toast.makeText(
                            context,
                            if (count > 0) "Đã lưu $count cookie cho ${platform.name}" else "Chưa tìm thấy cookie, hãy đăng nhập xong rồi bấm Lưu",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onDismiss = { activeCookiePlatform = null }
                )
            }
        }
    }
}

@Composable
private fun UpdateBanner(
    release: AppReleaseInfo,
    isDownloading: Boolean,
    progress: Float,
    onUpdateClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !isDownloading, onClick = onUpdateClick),
        color = Color.Transparent
    ) {
        Column(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(BrandBlue, BrandViolet)))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = AppVectorIcons.Update,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Có bản cập nhật mới ${release.tagName}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isDownloading) "Đang tải APK (${(progress * 100).toInt()}%)..." else "Bấm để tải và cài đặt ngay",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (isDownloading) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }
    }
}

@Composable
private fun DownloadTab(
    urlInput: String,
    onUrlChange: (String) -> Unit,
    wasFromExternalShare: Boolean,
    linkPreview: LinkPreviewInfo?,
    isLoadingPreview: Boolean,
    selectedImageUrls: Set<String>,
    onToggleImageUrl: (String) -> Unit,
    onSelectAllImages: () -> Unit,
    onClearSelectedImages: () -> Unit,
    mediaType: MediaType,
    onMediaTypeChange: (MediaType) -> Unit,
    videoQuality: VideoQuality,
    onVideoQualityChange: (VideoQuality) -> Unit,
    audioFormat: AudioFormat,
    onAudioFormatChange: (AudioFormat) -> Unit,
    downloadPlaylist: Boolean,
    onDownloadPlaylistChange: (Boolean) -> Unit,
    fastMode: Boolean,
    onFastModeChange: (Boolean) -> Unit,
    useCookies: Boolean,
    onUseCookiesChange: (Boolean) -> Unit,
    hasCookies: Boolean,
    storageSettings: StorageSettings,
    engineState: EngineState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenLibrary: () -> Unit,
    onPlayLatestDownloaded: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetryEngineInit: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchScope = rememberCoroutineScope()
    val isEngineReady = engineState is EngineState.Ready
    val detectedPlatform = remember(urlInput) { DetectedPlatform.detectFromUrl(urlInput) }
    val hasValidUrl = remember(urlInput) {
        val c = MainActivity.extractFirstUrl(urlInput)
        c.startsWith("http://") || c.startsWith("https://")
    }
    val isSearchQueryMode = urlInput.isNotBlank() && !hasValidUrl
    val galleryUrls = linkPreview?.galleryImageUrls.orEmpty()

    var searchSource by remember { mutableStateOf(SearchSource.YOUTUBE) }
    var homeSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var showHomeSuggestions by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var isLoadingMoreSearch by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<MediaSearchResult>>(emptyList()) }
    var nextSearchCursor by remember { mutableStateOf<SearchPageCursor?>(null) }
    var reachedSearchEnd by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var lastSearchedKey by remember { mutableStateOf("") }
    var showOnlinePreview by remember { mutableStateOf(false) }

    // Preserved search session so user can preview/inspect a picked result and return
    // straight back to the exact search list (including loaded pages) with 1 tap or Back!
    var savedSearchQuery by remember { mutableStateOf("") }
    var savedSearchSource by remember { mutableStateOf(SearchSource.YOUTUBE) }
    var savedSearchResults by remember { mutableStateOf<List<MediaSearchResult>>(emptyList()) }
    var savedSearchCursor by remember { mutableStateOf<SearchPageCursor?>(null) }
    var savedSearchReachedEnd by remember { mutableStateOf(false) }
    var pickedFromSearchUrl by remember { mutableStateOf<String?>(null) }

    val cleanedCurrentUrl = remember(urlInput) { MainActivity.extractFirstUrl(urlInput) }
    val canReturnToSearch = hasValidUrl &&
        savedSearchResults.isNotEmpty() &&
        savedSearchQuery.isNotBlank() &&
        pickedFromSearchUrl == cleanedCurrentUrl

    val returnToSearchResults: () -> Unit = {
        if (savedSearchResults.isNotEmpty() && savedSearchQuery.isNotBlank()) {
            searchSource = savedSearchSource
            searchResults = savedSearchResults
            nextSearchCursor = savedSearchCursor
            reachedSearchEnd = savedSearchReachedEnd
            lastSearchedKey = "${savedSearchSource.name}|$savedSearchQuery"
            searchError = null
            pickedFromSearchUrl = null
            onUrlChange(savedSearchQuery)
        }
    }

    // Pressing hardware/gesture Back after picking a search result returns smoothly to the search list!
    BackHandler(enabled = canReturnToSearch && !showOnlinePreview) {
        returnToSearchResults()
    }

    if (showOnlinePreview && hasValidUrl) {
        OnlineStreamPreviewDialog(
            sourceUrl = cleanedCurrentUrl,
            sourceLabel = linkPreview?.sourceName ?: LinkPreviewFetcher.detectSourceLabel(cleanedCurrentUrl),
            title = linkPreview?.title,
            thumbnail = linkPreview?.thumbnail,
            preferAudio = mediaType == MediaType.AUDIO,
            onBackToSearch = if (canReturnToSearch) {
                {
                    showOnlinePreview = false
                    returnToSearchResults()
                }
            } else null,
            onDownloadNow = onStartDownload,
            onDismiss = { showOnlinePreview = false }
        )
    }

    val triggerSearch: (SearchSource) -> Unit = { source ->
        val q = urlInput.trim()
        if (q.isNotBlank() && !hasValidUrl) {
            showHomeSuggestions = false
            homeSuggestions = emptyList()
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            searchSource = source
            isSearching = true
            isLoadingMoreSearch = false
            searchError = null
            nextSearchCursor = null
            reachedSearchEnd = false
            val requestKey = "${source.name}|$q"
            lastSearchedKey = requestKey
            searchScope.launch {
                val res = MediaSearchEngine.searchPage(q, source, cursor = null)
                if (lastSearchedKey != requestKey) return@launch
                isSearching = false
                res.onSuccess { page ->
                    searchResults = page.items
                    nextSearchCursor = page.nextCursor
                    reachedSearchEnd = page.nextCursor == null && page.items.isNotEmpty()
                    if (page.items.isEmpty()) {
                        searchError = "Không tìm thấy kết quả phù hợp trên ${source.label}"
                    }
                }.onFailure { err ->
                    searchResults = emptyList()
                    nextSearchCursor = null
                    searchError = "Lỗi tìm kiếm: ${err.message}"
                }
            }
        }
    }

    val loadMoreSearchResults: () -> Unit = {
        val cursor = nextSearchCursor
        val q = urlInput.trim()
        val requestKey = lastSearchedKey
        if (cursor != null && !isSearching && !isLoadingMoreSearch && q.isNotBlank()) {
            isLoadingMoreSearch = true
            searchError = null
            searchScope.launch {
                val res = MediaSearchEngine.searchPage(q, searchSource, cursor = cursor)
                if (lastSearchedKey != requestKey) return@launch
                isLoadingMoreSearch = false
                res.onSuccess { page ->
                    val existingIds = searchResults.mapTo(HashSet()) { it.id }
                    val fresh = page.items.filter { it.id !in existingIds }
                    if (fresh.isNotEmpty()) {
                        searchResults = searchResults + fresh
                    }
                    nextSearchCursor = if (fresh.isNotEmpty()) page.nextCursor else null
                    if (nextSearchCursor == null) {
                        reachedSearchEnd = true
                    }
                }.onFailure { err ->
                    searchError = "Không thể tải thêm: ${err.message}"
                }
            }
        }
    }

    // Debounced live YouTube search suggestions when typing a keyword in the Home search bar
    LaunchedEffect(urlInput, isSearchQueryMode, showHomeSuggestions) {
        val trimmed = urlInput.trim()
        if (!isSearchQueryMode || !showHomeSuggestions || trimmed.length < 2) {
            homeSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(220L)
        homeSuggestions = MediaSearchEngine.fetchSuggestions(trimmed, limit = 6)
    }

    LaunchedEffect(urlInput) {
        if (urlInput.isBlank()) {
            searchResults = emptyList()
            nextSearchCursor = null
            reachedSearchEnd = false
            searchError = null
            isSearching = false
            isLoadingMoreSearch = false
            lastSearchedKey = ""
            savedSearchQuery = ""
            savedSearchResults = emptyList()
            savedSearchCursor = null
            savedSearchReachedEnd = false
            pickedFromSearchUrl = null
        } else if (hasValidUrl) {
            searchResults = emptyList()
            nextSearchCursor = null
            reachedSearchEnd = false
            searchError = null
            isSearching = false
            isLoadingMoreSearch = false
            lastSearchedKey = ""
            if (pickedFromSearchUrl != cleanedCurrentUrl) {
                pickedFromSearchUrl = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Supported Platforms Showcase Dock (+ clear header so users know these are supported sources)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tải tệp bất kỳ từ 1.000+ website, ứng dụng...",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (detectedPlatform != null) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                        ) {
                            Text(
                                text = detectedPlatform.displayName,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DetectedPlatform.entries.forEach { platform ->
                        PlatformDockItem(
                            platform = platform,
                            isHighlighted = detectedPlatform == platform,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 2. Clean Link & Search Input Bar (paste link OR type song/video name to search YouTube/TikTok!)
        OutlinedTextField(
            value = urlInput,
            onValueChange = { next ->
                onUrlChange(next)
                val trimmed = next.trim()
                val looksLikeUrl = trimmed.startsWith("http://") || trimmed.startsWith("https://")
                showHomeSuggestions = !looksLikeUrl && trimmed.length >= 2
                if (!showHomeSuggestions) homeSuggestions = emptyList()
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    "Dán link hoặc tìm tên bài hát, video...",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    if (isSearchQueryMode) triggerSearch(searchSource)
                }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            ),
            trailingIcon = {
                if (isSearchQueryMode) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { triggerSearch(searchSource) },
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Tìm",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Tìm",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                        IconButton(onClick = { onUrlChange("") }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Clear, contentDescription = "Xóa", modifier = Modifier.size(18.dp))
                        }
                    }
                } else if (urlInput.isNotEmpty()) {
                    IconButton(onClick = { onUrlChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Xóa")
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val clip = clipboard.getText()?.text.orEmpty()
                                if (clip.isNotBlank()) {
                                    onUrlChange(MainActivity.extractFirstUrl(clip))
                                    showHomeSuggestions = false
                                    homeSuggestions = emptyList()
                                }
                            },
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppVectorIcons.Paste,
                                contentDescription = "Dán",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Dán",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        )

        // Live Autocomplete Suggestions for Home Search Bar
        if (isSearchQueryMode && showHomeSuggestions && homeSuggestions.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    homeSuggestions.forEachIndexed { idx, suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUrlChange(suggestion)
                                    showHomeSuggestions = false
                                    homeSuggestions = emptyList()
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    searchSource = SearchSource.YOUTUBE
                                    isSearching = true
                                    isLoadingMoreSearch = false
                                    searchError = null
                                    nextSearchCursor = null
                                    reachedSearchEnd = false
                                    val reqKey = "${SearchSource.YOUTUBE.name}|$suggestion"
                                    lastSearchedKey = reqKey
                                    searchScope.launch {
                                        val res = MediaSearchEngine.searchPage(suggestion, SearchSource.YOUTUBE, cursor = null)
                                        if (lastSearchedKey != reqKey) return@launch
                                        isSearching = false
                                        res.onSuccess { page ->
                                            searchResults = page.items
                                            nextSearchCursor = page.nextCursor
                                            reachedSearchEnd = page.nextCursor == null && page.items.isNotEmpty()
                                            if (page.items.isEmpty()) {
                                                searchError = "Không tìm thấy kết quả phù hợp trên YouTube"
                                            }
                                        }.onFailure { err ->
                                            searchResults = emptyList()
                                            nextSearchCursor = null
                                            searchError = "Lỗi tìm kiếm: ${err.message}"
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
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
                        if (idx < homeSuggestions.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }

        // 2B. Direct YouTube & TikTok Search Panel (appears automatically when typing a keyword!)
        AnimatedVisibility(
            visible = isSearchQueryMode,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            SearchResultsPanel(
                searchSource = searchSource,
                isSearching = isSearching,
                isLoadingMore = isLoadingMoreSearch,
                results = searchResults,
                canLoadMore = nextSearchCursor != null,
                reachedEnd = reachedSearchEnd,
                errorMessage = searchError,
                hasSearched = lastSearchedKey.isNotEmpty(),
                onSelectSource = { newSrc ->
                    searchSource = newSrc
                    triggerSearch(newSrc)
                },
                onLoadMore = loadMoreSearchResults,
                onPickResult = { picked ->
                    // Save current search session so user can return anytime to pick another track/video!
                    savedSearchQuery = urlInput.trim()
                    savedSearchSource = searchSource
                    savedSearchResults = searchResults
                    savedSearchCursor = nextSearchCursor
                    savedSearchReachedEnd = reachedSearchEnd
                    pickedFromSearchUrl = picked.videoUrl
                    searchError = null
                    onUrlChange(picked.videoUrl)
                }
            )
        }

        // 2C. Quick "Back to Search Results" bar whenever a link was picked from search
        AnimatedVisibility(
            visible = canReturnToSearch,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        RoundedCornerShape(13.dp)
                    )
                    .clickable(onClick = returnToSearchResults),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Quay lại",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Quay lại kết quả tìm kiếm \"$savedSearchQuery\" (${savedSearchResults.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Polished Media Preview Card (shown cleanly when a link is entered)
        AnimatedVisibility(
            visible = hasValidUrl,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            LinkPreviewCard(
                detectedPlatform = detectedPlatform,
                sourceLabel = linkPreview?.sourceName ?: LinkPreviewFetcher.detectSourceLabel(urlInput),
                wasFromExternalShare = wasFromExternalShare,
                preview = linkPreview,
                isLoading = isLoadingPreview,
                mediaType = mediaType,
                photoCount = galleryUrls.size,
                onPreviewPlay = { showOnlinePreview = true },
                onSwitchToImageTab = { onMediaTypeChange(MediaType.IMAGE) }
            )
        }

        // 4. Clean 3-Tab Segmented Bar (Video | Nhạc | Ảnh) + Dedicated Tab Content Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 3-Tab Segmented Track
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SegmentedSubTab(
                            label = "Video",
                            icon = AppVectorIcons.Video,
                            selected = mediaType == MediaType.VIDEO,
                            activeGradient = listOf(BrandCyan, BrandBlue),
                            onClick = { onMediaTypeChange(MediaType.VIDEO) },
                            modifier = Modifier.weight(1f)
                        )
                        SegmentedSubTab(
                            label = "Nhạc",
                            icon = AppVectorIcons.Music,
                            selected = mediaType == MediaType.AUDIO,
                            activeGradient = listOf(BrandViolet, BrandPink),
                            onClick = { onMediaTypeChange(MediaType.AUDIO) },
                            modifier = Modifier.weight(1f)
                        )
                        SegmentedSubTab(
                            label = if (galleryUrls.size > 1) "Ảnh (${galleryUrls.size})" else "Ảnh",
                            icon = AppVectorIcons.Image,
                            selected = mediaType == MediaType.IMAGE,
                            activeGradient = listOf(BrandEmerald, BrandCyan),
                            onClick = { onMediaTypeChange(MediaType.IMAGE) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Dedicated Content Panel for Each Sub-Tab
                AnimatedContent(
                    targetState = mediaType,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "tabPanel"
                ) { activeTab ->
                    when (activeTab) {
                        MediaType.VIDEO -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Độ phân giải Video",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                // Crisp symmetric 3x2 grid of quality pills
                                val rows = VideoQuality.entries.chunked(3)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rows.forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowItems.forEach { quality ->
                                                QualityGridPill(
                                                    label = quality.label,
                                                    selected = videoQuality == quality,
                                                    onClick = { onVideoQualityChange(quality) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MediaType.AUDIO -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Định dạng Âm thanh",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                AudioFormat.entries.forEach { format ->
                                    val selected = audioFormat == format
                                    val desc = when (format) {
                                        AudioFormat.ORIGINAL -> "Ưu tiên luồng Opus ~160k gốc (256k với YouTube Premium) • Sắc nét nhất"
                                        AudioFormat.M4A -> "M4A 128k tương thích 100% mọi thiết bị • TikTok xuất thẳng MP3 gốc"
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(13.dp))
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) BrandViolet else MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(13.dp)
                                            )
                                            .clickable { onAudioFormatChange(format) },
                                        color = if (selected) BrandViolet.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = format.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = desc,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (selected) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(BrandViolet),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MediaType.IMAGE -> {
                            ImagePickerSubPanel(
                                hasValidUrl = hasValidUrl,
                                isLoading = isLoadingPreview,
                                galleryUrls = galleryUrls,
                                selectedImageUrls = selectedImageUrls,
                                onToggleImageUrl = onToggleImageUrl,
                                onSelectAll = onSelectAllImages,
                                onClearAll = onClearSelectedImages
                            )
                        }
                    }
                }

                // Primary CTA Button inside the card (isolated state collector so progress ticks never recompose DownloadTab!)
                DownloadPrimaryActionButton(
                    mediaType = mediaType,
                    videoQuality = videoQuality,
                    galleryCount = galleryUrls.size,
                    selectedImgCount = galleryUrls.count { it in selectedImageUrls },
                    isEngineReady = isEngineReady,
                    engineState = engineState,
                    hasUrlInput = urlInput.isNotBlank(),
                    onStartDownload = onStartDownload,
                    onCancelDownload = onCancelDownload
                )
            }
        }

        // Engine error recovery card
        if (engineState is EngineState.Error) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Không thể khởi tạo lõi tải", fontWeight = FontWeight.Bold)
                    Text(engineState.message, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = onRetryEngineInit) {
                        Text("Thử khởi tạo lại")
                    }
                }
            }
        }

        // 5. Live Progress / Result Card (collects DownloadStateHolder.state locally!)
        DownloadStatusCardHost(
            onOpenLibrary = onOpenLibrary,
            onPlayLatest = onPlayLatestDownloaded
        )

        // 6. Clean Advanced Options & Storage Footer
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                OptionSwitchRow(
                    title = "Tải nhanh đa luồng",
                    subtitle = "Tải song song nhiều phân đoạn video",
                    checked = fastMode,
                    onCheckedChange = onFastModeChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                OptionSwitchRow(
                    title = "Dùng Cookie đã lưu",
                    subtitle = if (hasCookies) "Đã sẵn sàng cho FB / IG / Threads / X" else "Chưa lưu cookie (vào Cài đặt để đăng nhập)",
                    checked = useCookies,
                    onCheckedChange = onUseCookiesChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                OptionSwitchRow(
                    title = "Tải cả Playlist / Album",
                    subtitle = "Tắt để chỉ tải 1 video duy nhất",
                    checked = downloadPlaylist,
                    onCheckedChange = onDownloadPlaylistChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenSettings)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppVectorIcons.Folder,
                        contentDescription = null,
                        tint = BrandEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    val saveDesc = if (storageSettings.mode == StorageMode.CUSTOM && !storageSettings.customDisplayPath.isNullOrBlank()) {
                        "Nơi lưu: ${storageSettings.customDisplayPath}"
                    } else {
                        "Download/Download All • Videos / Musics / Images"
                    }
                    Text(
                        text = saveDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Đổi",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultsPanel(
    searchSource: SearchSource,
    isSearching: Boolean,
    isLoadingMore: Boolean,
    results: List<MediaSearchResult>,
    canLoadMore: Boolean,
    reachedEnd: Boolean,
    errorMessage: String?,
    hasSearched: Boolean,
    onSelectSource: (SearchSource) -> Unit,
    onLoadMore: () -> Unit,
    onPickResult: (MediaSearchResult) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tìm trên:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                SearchSource.entries.forEach { src ->
                    val selected = searchSource == src
                    val brand = if (src == SearchSource.YOUTUBE) DetectedPlatform.YOUTUBE else DetectedPlatform.TIKTOK
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectSource(src) },
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OfficialPlatformIcon(platform = brand, size = 18.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = src.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (isSearching) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                )
            }

            if (!hasSearched && !isSearching) {
                Text(
                    text = "Bấm nút Tìm hoặc chọn YouTube / TikTok để tìm nhanh bài hát hoặc video.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (results.isNotEmpty()) {
                Text(
                    text = "Đang hiển thị ${results.size} kết quả từ ${searchSource.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    results.forEach { item ->
                        SearchResultRow(
                            item = item,
                            onClick = { onPickResult(item) }
                        )
                    }
                }

                if (canLoadMore) {
                    OutlinedButton(
                        onClick = onLoadMore,
                        enabled = !isLoadingMore,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isLoadingMore) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Đang tải thêm kết quả...", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = AppVectorIcons.ChevronDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Tải thêm kết quả", fontWeight = FontWeight.Bold)
                        }
                    }
                } else if (reachedEnd) {
                    Text(
                        text = "Đã hiển thị hết kết quả tìm kiếm.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    item: MediaSearchResult,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, key1 = item.thumbnailUrl) {
        val url = item.thumbnailUrl
        if (!url.isNullOrBlank()) {
            value = LinkPreviewFetcher.loadThumbnail(context, url, maxWidth = 320)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(58.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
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
                } else {
                    OfficialPlatformIcon(
                        platform = if (item.source == SearchSource.YOUTUBE) DetectedPlatform.YOUTUBE else DetectedPlatform.TIKTOK,
                        size = 24.dp
                    )
                }
                if (item.durationText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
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

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = item.author,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(6.dp))

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "Chọn",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun SegmentedSubTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    activeGradient: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(
                if (selected) Brush.horizontalGradient(activeGradient)
                else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QualityGridPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(11.dp)
            )
            .clickable(onClick = onClick),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ImagePickerSubPanel(
    hasValidUrl: Boolean,
    isLoading: Boolean,
    galleryUrls: List<String>,
    selectedImageUrls: Set<String>,
    onToggleImageUrl: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            !hasValidUrl -> {
                Text(
                    text = "Dán link bài đăng có ảnh từ TikTok, X (Twitter), Instagram, Threads, Facebook, YouTube hoặc link ảnh trực tiếp để xem và chọn từng ảnh muốn tải.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            isLoading && galleryUrls.isEmpty() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Đang quét danh sách ảnh từ bài viết...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            galleryUrls.size > 1 -> {
                val selectedCount = galleryUrls.count { it in selectedImageUrls }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Chọn ảnh muốn tải ($selectedCount/${galleryUrls.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = {
                            if (selectedCount == galleryUrls.size) onClearAll() else onSelectAll()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (selectedCount == galleryUrls.size) "Bỏ chọn hết" else "Chọn tất cả",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // 3-column selectable thumbnail grid
                val rows = galleryUrls.withIndex().chunked(3)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowEntries ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowEntries.forEach { indexed ->
                                SelectablePhotoTile(
                                    index = indexed.index + 1,
                                    imageUrl = indexed.value,
                                    selected = indexed.value in selectedImageUrls,
                                    onClick = { onToggleImageUrl(indexed.value) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowEntries.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            galleryUrls.size == 1 -> {
                Text(
                    text = "Đã tìm thấy 1 ảnh từ liên kết này. Bấm nút bên dưới để lưu về Thư viện Ảnh.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            else -> {
                Text(
                    text = "Bấm \"Tải Ảnh ngay\" để quét sâu và tải ảnh từ liên kết này (lưu vào Download/Download All/Images).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SelectablePhotoTile(
    index: Int,
    imageUrl: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = imageUrl) {
        value = LinkPreviewFetcher.loadThumbnail(context, imageUrl, maxWidth = 360)
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) BrandEmerald else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
    ) {
        val photoImg = remember(bitmap) { bitmap?.asImageBitmap() }
        if (photoImg != null) {
            Image(
                bitmap = photoImg,
                contentDescription = "Ảnh $index",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }

        // Subtle dimming scrim when unselected so chosen photos stand out clearly
        if (!selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
            )
        }

        // Photo number badge (bottom-left)
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(5.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = "#$index",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Selection checkmark circle (top-right)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) BrandEmerald else Color.Black.copy(alpha = 0.45f))
                .border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Đã chọn",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun LinkPreviewCard(
    detectedPlatform: DetectedPlatform?,
    sourceLabel: String,
    wasFromExternalShare: Boolean,
    preview: LinkPreviewInfo?,
    isLoading: Boolean,
    mediaType: MediaType,
    photoCount: Int,
    onPreviewPlay: () -> Unit,
    onSwitchToImageTab: () -> Unit
) {
    val canStreamPreview = mediaType != MediaType.IMAGE && preview?.suggestedMediaType != MediaType.IMAGE
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row: Official miniature platform icon + Source name + Multi-photo badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (detectedPlatform != null) {
                        OfficialPlatformIcon(platform = detectedPlatform, size = 22.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = if (wasFromExternalShare) "Chia sẻ từ $sourceLabel" else "Nguồn: $sourceLabel",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    if (preview != null) {
                        val (recLabel, recColor) = when (preview.suggestedMediaType) {
                            MediaType.IMAGE -> (if (photoCount > 1) "$photoCount ảnh" else "Đề xuất: Ảnh") to (if (isDarkTheme) BrandEmerald else Color(0xFF047857))
                            MediaType.AUDIO -> "Đề xuất: Nhạc" to (if (isDarkTheme) BrandPink else Color(0xFFBE185D))
                            MediaType.VIDEO -> "Đề xuất: Video" to (if (isDarkTheme) BrandCyan else Color(0xFF0284C7))
                        }
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (preview.suggestedMediaType == MediaType.IMAGE) onSwitchToImageTab()
                                },
                            color = recColor.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = recLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = recColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
            }

            // Thumbnail (with 1-tap Play Preview badge) + Title + Author + Preview Button
            val thumbBitmap = preview?.thumbnail
            if (thumbBitmap != null || !preview?.title.isNullOrBlank() || canStreamPreview) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (thumbBitmap != null) {
                        Box(
                            modifier = Modifier
                                .width(110.dp)
                                .aspectRatio(16f / 10f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(0.75.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                                .clickable(enabled = canStreamPreview, onClick = onPreviewPlay),
                            contentAlignment = Alignment.Center
                        ) {
                            val previewImg = remember(thumbBitmap) { thumbBitmap.asImageBitmap() }
                            Image(
                                bitmap = previewImg,
                                contentDescription = "Ảnh xem trước",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (canStreamPreview) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.62f))
                                        .border(1.2.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Xem trước",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = preview?.title ?: "Liên kết từ $sourceLabel",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        preview?.author?.takeIf { it.isNotBlank() }?.let { author ->
                            Text(
                                text = author,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (canStreamPreview) {
                            val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
                            val pillColor = if (mediaType == MediaType.AUDIO) {
                                if (isDarkTheme) BrandPink else Color(0xFFBE185D)
                            } else {
                                if (isDarkTheme) BrandCyan else Color(0xFF0284C7)
                            }
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .border(1.dp, pillColor.copy(alpha = 0.55f), RoundedCornerShape(9.dp))
                                    .clickable(onClick = onPreviewPlay),
                                color = pillColor.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = pillColor,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (mediaType == MediaType.AUDIO) "Nghe thử ngay" else "Xem trước ngay",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = pillColor,
                                        maxLines = 1,
                                        softWrap = false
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
private fun OptionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MusicMiniPlayerHost(
    showFullMusicPlayer: Boolean,
    onExpand: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val musicState by MusicPlayerController.state.collectAsStateWithLifecycle()
    AnimatedVisibility(
        visible = musicState.hasActiveTrack && !showFullMusicPlayer,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        MusicMiniPlayerBar(
            state = musicState,
            onExpand = onExpand,
            onTogglePlayPause = { MusicPlayerController.togglePlayPause(context) },
            onNext = { MusicPlayerController.next(context) },
            onClose = {
                onClose()
                MusicPlayerController.stop(context)
            }
        )
    }
}

@Composable
private fun FullMusicPlayerHost(
    onMinimize: () -> Unit,
    onShare: (DownloadedMediaItem) -> Unit,
    onOpenExternal: (DownloadedMediaItem) -> Unit,
    onDownloadOnlineTrack: (DownloadedMediaItem) -> Unit
) {
    val musicState by MusicPlayerController.state.collectAsStateWithLifecycle()
    if (musicState.hasActiveTrack) {
        FullMusicPlayerOverlay(
            state = musicState,
            onMinimize = onMinimize,
            onShare = onShare,
            onOpenExternal = onOpenExternal,
            onDownloadOnlineTrack = onDownloadOnlineTrack
        )
    }
}

@Composable
private fun DownloadPrimaryActionButton(
    mediaType: MediaType,
    videoQuality: VideoQuality,
    galleryCount: Int,
    selectedImgCount: Int,
    isEngineReady: Boolean,
    engineState: EngineState,
    hasUrlInput: Boolean,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit
) {
    val downloadState by DownloadStateHolder.state.collectAsStateWithLifecycle()
    val isRunning = downloadState is DownloadTaskState.Running
    if (isRunning) {
        Button(
            onClick = onCancelDownload,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) {
            Icon(Icons.Default.Close, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Hủy tải xuống", fontWeight = FontWeight.Bold)
        }
    } else {
        val canStart = (isEngineReady || mediaType == MediaType.IMAGE) &&
            hasUrlInput &&
            !(mediaType == MediaType.IMAGE && galleryCount > 0 && selectedImgCount == 0)

        val btnBrush = if (canStart) {
            Brush.horizontalGradient(
                when (mediaType) {
                    MediaType.VIDEO -> listOf(BrandCyan, BrandBlue, BrandViolet)
                    MediaType.AUDIO -> listOf(BrandViolet, BrandPink)
                    MediaType.IMAGE -> listOf(BrandEmerald, BrandCyan)
                }
            )
        } else {
            Brush.horizontalGradient(
                listOf(
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }

        val ctaText = when (mediaType) {
            MediaType.VIDEO -> "Tải Video (${videoQuality.label})"
            MediaType.AUDIO -> "Tải Nhạc ngay"
            MediaType.IMAGE -> when {
                galleryCount > 1 && selectedImgCount > 0 -> "Tải $selectedImgCount/$galleryCount ảnh đã chọn"
                galleryCount > 1 -> "Hãy chọn ít nhất 1 ảnh"
                else -> "Tải Ảnh ngay"
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(btnBrush)
                .clickable(enabled = canStart, onClick = onStartDownload),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isEngineReady && mediaType != MediaType.IMAGE && engineState is EngineState.Initializing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Đang khởi tạo lõi tải...",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Icon(
                        imageVector = AppVectorIcons.Download,
                        contentDescription = null,
                        tint = if (canStart) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = ctaText,
                        color = if (canStart) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadStatusCardHost(
    onOpenLibrary: () -> Unit,
    onPlayLatest: () -> Unit
) {
    val downloadState by DownloadStateHolder.state.collectAsStateWithLifecycle()
    DownloadStatusCard(
        state = downloadState,
        onOpenLibrary = onOpenLibrary,
        onPlayLatest = onPlayLatest
    )
}

@Composable
private fun DownloadStatusCard(
    state: DownloadTaskState,
    onOpenLibrary: () -> Unit,
    onPlayLatest: () -> Unit
) {
    AnimatedVisibility(
        visible = state !is DownloadTaskState.Idle,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        when (state) {
            is DownloadTaskState.Idle -> Unit

            is DownloadTaskState.Running -> {
                val animatedProgress by animateFloatAsState(
                    targetValue = (state.progress / 100f).coerceIn(0f, 1f),
                    label = "dlProgress"
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Đang tải xuống...", fontWeight = FontWeight.Bold)
                            if (state.progress >= 0f) {
                                Text(
                                    "${state.progress.toInt().coerceIn(0, 100)}%",
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (state.progress >= 0f) {
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape)
                            )
                        }
                        Text(
                            text = state.statusLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            is DownloadTaskState.Success -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = BrandEmerald.copy(alpha = 0.16f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(BrandEmerald),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Text("Tải thành công!", fontWeight = FontWeight.Bold)
                        }
                        Text(state.summary, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onPlayLatest,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Phát ngay")
                            }
                            OutlinedButton(
                                onClick = onOpenLibrary,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Thư viện")
                            }
                        }
                    }
                }
            }

            is DownloadTaskState.Failed -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text("Tải thất bại", fontWeight = FontWeight.Bold)
                        }
                        Text(state.message, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Mẹo: Với link Facebook / Instagram / Threads / X, hãy vào Cài đặt → Đăng nhập Cookie hoặc thử đổi mạng 4G/5G.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            is DownloadTaskState.Cancelled -> {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Text(
                        text = "Đã hủy tác vụ tải xuống.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

