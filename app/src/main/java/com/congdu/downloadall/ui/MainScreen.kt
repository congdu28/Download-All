package com.congdu.downloadall.ui

import android.content.Intent
import android.graphics.Bitmap
import android.text.format.Formatter
import android.widget.Toast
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.congdu.downloadall.BuildConfig
import com.congdu.downloadall.DownloadAllApp
import com.congdu.downloadall.EngineState
import com.congdu.downloadall.MainActivity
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
import com.congdu.downloadall.data.LinkPreviewFetcher
import com.congdu.downloadall.data.LinkPreviewInfo
import com.congdu.downloadall.data.MediaExporter
import com.congdu.downloadall.data.MediaType
import com.congdu.downloadall.data.SavedMediaKind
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
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var urlInput by remember { mutableStateOf("") }
    var wasFromExternalShare by remember { mutableStateOf(false) }
    var mediaType by remember { mutableStateOf(MediaType.VIDEO) }
    var videoQuality by remember { mutableStateOf(VideoQuality.BEST) }
    var audioFormat by remember { mutableStateOf(AudioFormat.M4A) }
    var downloadPlaylist by remember { mutableStateOf(false) }
    var fastMode by remember { mutableStateOf(true) }
    var useCookies by remember { mutableStateOf(true) }

    // Link preview & multi-photo picker state
    var linkPreview by remember { mutableStateOf<LinkPreviewInfo?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }
    var selectedImageUrls by remember { mutableStateOf<Set<String>>(emptySet()) }

    val engineState by DownloadAllApp.engineState.collectAsStateWithLifecycle()
    val downloadState by DownloadStateHolder.state.collectAsStateWithLifecycle()
    val libraryRefreshSignal by DownloadStateHolder.libraryRefreshSignal.collectAsStateWithLifecycle()
    val musicState by MusicPlayerController.state.collectAsStateWithLifecycle()

    var libraryItems by remember { mutableStateOf<List<DownloadedMediaItem>>(emptyList()) }
    var itemPendingDelete by remember { mutableStateOf<DownloadedMediaItem?>(null) }
    var activePlayerSession by remember { mutableStateOf<Pair<List<DownloadedMediaItem>, Int>?>(null) }
    var showFullMusicPlayer by remember { mutableStateOf(false) }

    var storageSettings by remember { mutableStateOf(AppPreferences.getStorageSettings(context)) }
    var savedCookieDomains by remember { mutableStateOf(CookieStorage.getSavedDomains(context)) }
    var activeCookiePlatform by remember { mutableStateOf<CookiePlatform?>(null) }

    // App update state (from GitHub Releases)
    var availableRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var isCheckingAppUpdate by remember { mutableStateOf(false) }
    var appUpdateMessage by remember { mutableStateOf<String?>(null) }
    var isDownloadingApk by remember { mutableStateOf(false) }
    var apkDownloadProgress by remember { mutableFloatStateOf(0f) }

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
                libraryItems = withContext(Dispatchers.IO) { MediaExporter.loadDownloadedItems(context) }
            }
        }
    }

    // Silent auto-check on startup
    LaunchedEffect(Unit) {
        val result = AppUpdater.checkForUpdate()
        if (result is AppUpdateResult.UpdateAvailable) {
            availableRelease = result.release
        }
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

    // Debounced auto-preview fetcher (source + title + thumbnail + multi-photo gallery URLs)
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
        isLoadingPreview = false
    }

    LaunchedEffect(selectedTab, libraryRefreshSignal) {
        if (selectedTab == 1 || libraryRefreshSignal > 0L) {
            libraryItems = withContext(Dispatchers.IO) {
                MediaExporter.loadDownloadedItems(context)
            }
        }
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
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(item.uri, item.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Mở bằng")) }
            .onFailure {
                Toast.makeText(context, "Không tìm thấy ứng dụng để mở tệp này", Toast.LENGTH_SHORT).show()
            }
    }

    val shareMediaItem: (DownloadedMediaItem) -> Unit = { item ->
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Chia sẻ tệp"))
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

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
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
                                    val (dotColor, statusText) = when (val st = engineState) {
                                        is EngineState.Initializing -> Color(0xFFF59E0B) to "Đang khởi tạo..."
                                        is EngineState.Ready -> BrandEmerald to "Sẵn sàng • yt-dlp ${st.ytDlpVersion.take(10)}"
                                        is EngineState.Error -> MaterialTheme.colorScheme.error to "Lỗi khởi tạo"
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
                    AnimatedVisibility(
                        visible = musicState.hasActiveTrack && !showFullMusicPlayer,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        MusicMiniPlayerBar(
                            state = musicState,
                            onExpand = { showFullMusicPlayer = true },
                            onTogglePlayPause = { MusicPlayerController.togglePlayPause(context) },
                            onNext = { MusicPlayerController.next(context) },
                            onClose = {
                                showFullMusicPlayer = false
                                MusicPlayerController.stop(context)
                            }
                        )
                    }
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(AppVectorIcons.Download, contentDescription = null) },
                            label = { Text("Tải về") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(AppVectorIcons.Folder, contentDescription = null) },
                            label = { Text("Đã tải (${libraryItems.size})") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                            label = { Text(if (availableRelease != null) "Cài đặt •" else "Cài đặt") }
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
                    visible = availableRelease != null && selectedTab != 2,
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
                            downloadState = downloadState,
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
                            onOpenLibrary = { selectedTab = 1 },
                            onPlayLatestDownloaded = {
                                scope.launch {
                                    val fresh = withContext(Dispatchers.IO) {
                                        MediaExporter.loadDownloadedItems(context)
                                    }
                                    libraryItems = fresh
                                    val newest = fresh.firstOrNull()
                                    if (newest != null) {
                                        openInAppPlayer(newest, fresh)
                                    } else {
                                        selectedTab = 1
                                    }
                                }
                            },
                            onOpenSettings = { selectedTab = 2 },
                            onRetryEngineInit = {
                                (context.applicationContext as? DownloadAllApp)?.initEngineAsync(context.applicationContext)
                            }
                        )

                        1 -> LibraryTab(
                            items = libraryItems,
                            storageSettings = storageSettings,
                            onRefresh = {
                                scope.launch {
                                    libraryItems = withContext(Dispatchers.IO) {
                                        MediaExporter.loadDownloadedItems(context)
                                    }
                                }
                            },
                            onOpenItem = { item -> openInAppPlayer(item, libraryItems) },
                            onShareItem = { item -> shareMediaItem(item) },
                            onRequestDeleteItem = { item -> itemPendingDelete = item }
                        )

                        2 -> SettingsTab(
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
                                appUpdateMessage = "Đang kiểm tra GitHub Releases..."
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

        // Full-screen Real Music Player (backed by MusicPlaybackService + AudioFocus + MediaSession)
        if (showFullMusicPlayer && musicState.hasActiveTrack) {
            FullMusicPlayerOverlay(
                state = musicState,
                onMinimize = { showFullMusicPlayer = false },
                onShare = shareMediaItem,
                onOpenExternal = openExternalApp
            )
        }

        // Full-screen in-Activity Media Player (Video / Zoomable Photo)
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
    downloadState: DownloadTaskState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenLibrary: () -> Unit,
    onPlayLatestDownloaded: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetryEngineInit: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val isRunning = downloadState is DownloadTaskState.Running
    val isEngineReady = engineState is EngineState.Ready
    val detectedPlatform = remember(urlInput) { DetectedPlatform.detectFromUrl(urlInput) }
    val hasValidUrl = remember(urlInput) {
        val c = MainActivity.extractFirstUrl(urlInput)
        c.startsWith("http://") || c.startsWith("https://")
    }
    val galleryUrls = linkPreview?.galleryImageUrls.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Evenly-spaced 6 Official Brand Icons Dock
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 10.dp),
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

        // 2. Clean Link Input Bar
        OutlinedTextField(
            value = urlInput,
            onValueChange = onUrlChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    "Dán hoặc chia sẻ link vào đây...",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            trailingIcon = {
                if (urlInput.isNotEmpty()) {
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
                photoCount = galleryUrls.size,
                onSwitchToImageTab = { onMediaTypeChange(MediaType.IMAGE) }
            )
        }

        // 4. Clean 3-Tab Segmented Bar (Video | Nhạc | Ảnh) + Dedicated Tab Content Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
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
                                        AudioFormat.M4A -> "Tương thích mọi máy • Riêng TikTok xuất thẳng MP3 gốc"
                                        AudioFormat.ORIGINAL -> "Giữ nguyên luồng âm thanh bitrate cao nhất (Opus / M4A)"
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

                // Primary CTA Button inside the card for tight visual hierarchy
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
                    val selectedImgCount = galleryUrls.count { it in selectedImageUrls }
                    val canStart = (isEngineReady || mediaType == MediaType.IMAGE) &&
                        urlInput.isNotBlank() &&
                        !(mediaType == MediaType.IMAGE && galleryUrls.isNotEmpty() && selectedImgCount == 0)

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
                            galleryUrls.size > 1 && selectedImgCount > 0 -> "Tải $selectedImgCount/${galleryUrls.size} ảnh đã chọn"
                            galleryUrls.size > 1 -> "Hãy chọn ít nhất 1 ảnh"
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

        // 5. Live Progress / Result Card
        DownloadStatusCard(
            state = downloadState,
            onOpenLibrary = onOpenLibrary,
            onPlayLatest = onPlayLatestDownloaded
        )

        // 6. Clean Advanced Options & Storage Footer
        Surface(
            modifier = Modifier.fillMaxWidth(),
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
                        "Lưu tự động: Movies / Music / Pictures"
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
                    text = "Bấm \"Tải Ảnh ngay\" để quét sâu và tải ảnh từ liên kết này (lưu vào Pictures/DownloadAll).",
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
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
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
    photoCount: Int,
    onSwitchToImageTab: () -> Unit
) {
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
                    if (photoCount > 1) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onSwitchToImageTab),
                            color = BrandEmerald.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = "$photoCount ảnh • Chọn",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BrandEmerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
            }

            // Thumbnail + Title + Author
            val thumbBitmap = preview?.thumbnail
            if (thumbBitmap != null || !preview?.title.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (thumbBitmap != null) {
                        Image(
                            bitmap = thumbBitmap.asImageBitmap(),
                            contentDescription = "Ảnh xem trước",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(108.dp)
                                .aspectRatio(16f / 10f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(0.75.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

@Composable
private fun LibraryTab(
    items: List<DownloadedMediaItem>,
    storageSettings: StorageSettings,
    onRefresh: () -> Unit,
    onOpenItem: (DownloadedMediaItem) -> Unit,
    onShareItem: (DownloadedMediaItem) -> Unit,
    onRequestDeleteItem: (DownloadedMediaItem) -> Unit
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
    var selectedFilter by remember { mutableStateOf<SavedMediaKind?>(null) }

    val filteredItems = remember(items, selectedFilter) {
        if (selectedFilter == null) items else items.filter { it.kind == selectedFilter }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Thư viện (${filteredItems.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val folderSubtitle = if (storageSettings.mode == StorageMode.CUSTOM && !storageSettings.customDisplayPath.isNullOrBlank()) {
                    storageSettings.customDisplayPath
                } else {
                    "Movies / Music / Pictures → DownloadAll"
                }
                Text(
                    folderSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = "Làm mới")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedFilter == null,
                onClick = { selectedFilter = null },
                label = { Text("Tất cả (${items.size})") }
            )
            FilterChip(
                selected = selectedFilter == SavedMediaKind.VIDEO,
                onClick = { selectedFilter = SavedMediaKind.VIDEO },
                label = { Text("Video") }
            )
            FilterChip(
                selected = selectedFilter == SavedMediaKind.AUDIO,
                onClick = { selectedFilter = SavedMediaKind.AUDIO },
                label = { Text("Nhạc") }
            )
            FilterChip(
                selected = selectedFilter == SavedMediaKind.IMAGE,
                onClick = { selectedFilter = SavedMediaKind.IMAGE },
                label = { Text("Ảnh") }
            )
        }

        if (filteredItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = AppVectorIcons.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Chưa có tệp nào trong mục này",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(16.dp)
            ) {
                items(filteredItems, key = { it.uri.toString() }) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenItem(item) },
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val (iconVec, badgeColors) = when (item.kind) {
                                SavedMediaKind.VIDEO -> AppVectorIcons.Video to listOf(BrandCyan, BrandBlue)
                                SavedMediaKind.AUDIO -> AppVectorIcons.Music to listOf(BrandViolet, BrandPink)
                                SavedMediaKind.IMAGE -> AppVectorIcons.Image to listOf(BrandEmerald, BrandAmber)
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Brush.linearGradient(badgeColors)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = iconVec,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                val sizeStr = Formatter.formatShortFileSize(context, item.sizeBytes)
                                val dateStr = dateFormat.format(Date(item.dateAddedSeconds * 1000L))
                                Text(
                                    text = "$sizeStr • $dateStr",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onOpenItem(item) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Mở", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { onShareItem(item) }) {
                                Icon(Icons.Default.Share, contentDescription = "Chia sẻ")
                            }
                            IconButton(onClick = { onRequestDeleteItem(item) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Xóa", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTab(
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
    var isUpdatingYtDlp by remember { mutableStateOf(false) }
    var ytDlpMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Download Folder Storage Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppVectorIcons.Folder, contentDescription = null, tint = BrandEmerald)
                    Spacer(Modifier.width(8.dp))
                    Text("Nơi lưu tệp tải về", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = storageSettings.mode == StorageMode.AUTO,
                        onClick = onSelectAutoStorage,
                        label = { Text("Tự động (Mặc định)") }
                    )
                    FilterChip(
                        selected = storageSettings.mode == StorageMode.CUSTOM,
                        onClick = onPickCustomFolder,
                        label = { Text("Thư mục tùy chọn") }
                    )
                }

                val currentPathText = if (storageSettings.mode == StorageMode.CUSTOM && !storageSettings.customDisplayPath.isNullOrBlank()) {
                    "Đang lưu tại: ${storageSettings.customDisplayPath}"
                } else {
                    "Tự động phân loại:\n• Video → Movies/DownloadAll\n• Nhạc → Music/DownloadAll\n• Ảnh → Pictures/DownloadAll"
                }
                Text(
                    text = currentPathText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(onClick = onPickCustomFolder) {
                    Text(
                        if (storageSettings.mode == StorageMode.CUSTOM) "Đổi thư mục lưu..." else "Chọn thư mục tùy chọn..."
                    )
                }
            }
        }

        // 2. In-app GitHub Release Updater Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppVectorIcons.Update, contentDescription = null, tint = BrandCyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Cập nhật ứng dụng", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Phiên bản hiện tại: v${BuildConfig.VERSION_NAME}\nTự động kiểm tra và tải APK mới nhất từ GitHub Releases.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        enabled = !isCheckingAppUpdate && !isDownloadingApk,
                        onClick = onCheckAppUpdate
                    ) {
                        Text(if (isCheckingAppUpdate) "Đang kiểm tra..." else "Kiểm tra bản mới")
                    }

                    availableRelease?.let { rel ->
                        Button(
                            enabled = !isDownloadingApk,
                            onClick = { onDownloadAppUpdate(rel) }
                        ) {
                            Text(if (isDownloadingApk) "Đang tải..." else "Tải ${rel.tagName}")
                        }
                    }
                }

                if (isCheckingAppUpdate) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (isDownloadingApk) {
                    LinearProgressIndicator(
                        progress = { apkDownloadProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
                appUpdateMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // 3. yt-dlp Core Update Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppVectorIcons.Download, contentDescription = null, tint = BrandViolet)
                    Spacer(Modifier.width(8.dp))
                    Text("Cập nhật lõi yt-dlp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                val currentVer = (engineState as? EngineState.Ready)?.ytDlpVersion ?: "Chưa sẵn sàng"
                Text(
                    "Lõi hiện tại: $currentVer\nCập nhật ngay khi YouTube/TikTok đổi thuật toán mà không cần cài lại app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                            "GitHub đang giới hạn tốc độ tạm thời trên mạng này. Hãy thử lại sau ít phút hoặc chuyển sang 4G/5G."
                                        } else {
                                            "Lỗi cập nhật: $msg"
                                        }
                                    }
                                }
                                ytDlpMessage = result
                                isUpdatingYtDlp = false
                            }
                        }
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
                                            "GitHub đang giới hạn tốc độ tạm thời trên mạng này. Hãy thử lại sau ít phút hoặc chuyển sang 4G/5G."
                                        } else {
                                            "Lỗi cập nhật: $msg"
                                        }
                                    }
                                }
                                ytDlpMessage = result
                                isUpdatingYtDlp = false
                            }
                        }
                    ) {
                        Text("Bản Nightly")
                    }
                }

                if (isUpdatingYtDlp) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                ytDlpMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // 4. Cookie Manager Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppVectorIcons.Key, contentDescription = null, tint = BrandPink)
                    Spacer(Modifier.width(8.dp))
                    Text("Quản lý Cookie (FB / IG / Threads / X)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Đăng nhập 1 lần để tải video riêng tư, Story, Reel. Cookie chỉ lưu cục bộ trên điện thoại của bạn.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CookieStorage.platforms.forEach { platform ->
                        OutlinedButton(onClick = { onOpenCookieLogin(platform) }) {
                            Text(platform.name)
                        }
                    }
                }

                if (savedDomains.isNotEmpty()) {
                    Text(
                        "Đã lưu cookie: ${savedDomains.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = BrandEmerald
                    )
                    OutlinedButton(
                        onClick = onClearCookies,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Xóa toàn bộ Cookie")
                    }
                }
            }
        }
    }
}
