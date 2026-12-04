package com.congdu.downloadall.ui

import android.content.Intent
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

    // Link preview state
    var linkPreview by remember { mutableStateOf<LinkPreviewInfo?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }

    val engineState by DownloadAllApp.engineState.collectAsStateWithLifecycle()
    val downloadState by DownloadStateHolder.state.collectAsStateWithLifecycle()
    val libraryRefreshSignal by DownloadStateHolder.libraryRefreshSignal.collectAsStateWithLifecycle()

    var libraryItems by remember { mutableStateOf<List<DownloadedMediaItem>>(emptyList()) }
    var itemPendingDelete by remember { mutableStateOf<DownloadedMediaItem?>(null) }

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

    // Debounced auto-preview fetcher (source + title + thumbnail)
    LaunchedEffect(urlInput) {
        val cleaned = MainActivity.extractFirstUrl(urlInput)
        if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
            linkPreview = null
            isLoadingPreview = false
            return@LaunchedEffect
        }
        if (linkPreview?.url == cleaned) return@LaunchedEffect

        isLoadingPreview = true
        delay(350)
        val fetched = LinkPreviewFetcher.fetchPreview(context, cleaned)
        linkPreview = fetched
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
                            AppLogoBadge(modifier = Modifier.size(38.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Download All", fontWeight = FontWeight.ExtraBold)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val (dotColor, statusText) = when (val st = engineState) {
                                        is EngineState.Initializing -> Color(0xFFF59E0B) to "Đang khởi tạo..."
                                        is EngineState.Ready -> BrandEmerald to "yt-dlp ${st.ytDlpVersion}"
                                        is EngineState.Error -> MaterialTheme.colorScheme.error to "Lỗi khởi tạo"
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                )
            },
            bottomBar = {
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
                                if (it.isBlank()) wasFromExternalShare = false
                            },
                            wasFromExternalShare = wasFromExternalShare,
                            linkPreview = linkPreview,
                            isLoadingPreview = isLoadingPreview,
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
                                            useCookies = useCookies
                                        )
                                    )
                                }
                            },
                            onCancelDownload = { DownloadService.cancel(context) },
                            onOpenLibrary = { selectedTab = 1 },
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
                            onOpenItem = { item ->
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(item.uri, item.mimeType)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(Intent.createChooser(intent, "Mở bằng")) }
                                    .onFailure {
                                        Toast.makeText(context, "Không tìm thấy ứng dụng để mở tệp này", Toast.LENGTH_SHORT).show()
                                    }
                            },
                            onShareItem = { item ->
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = item.mimeType
                                    putExtra(Intent.EXTRA_STREAM, item.uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Chia sẻ tệp"))
                            },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadTab(
    urlInput: String,
    onUrlChange: (String) -> Unit,
    wasFromExternalShare: Boolean,
    linkPreview: LinkPreviewInfo?,
    isLoadingPreview: Boolean,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Colorful supported platform icons strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DetectedPlatform.entries.forEach { platform ->
                PlatformBadgeItem(
                    platform = platform,
                    isHighlighted = detectedPlatform == platform
                )
            }
        }

        // URL Input Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = onUrlChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Dán link YouTube, TikTok, FB, IG, X, Threads...") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    trailingIcon = {
                        if (urlInput.isNotEmpty()) {
                            IconButton(onClick = { onUrlChange("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Xóa")
                            }
                        } else {
                            IconButton(onClick = {
                                val clip = clipboard.getText()?.text.orEmpty()
                                if (clip.isNotBlank()) {
                                    onUrlChange(MainActivity.extractFirstUrl(clip))
                                }
                            }) {
                                Icon(AppVectorIcons.Paste, contentDescription = "Dán")
                            }
                        }
                    }
                )

                // Rich Link Preview Card (Source App Badge + Thumbnail + Title)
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
                        isLoading = isLoadingPreview
                    )
                }

                // Segmented Mode Toggle (Video vs Music vs Image)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModeCardButton(
                        label = "Video",
                        icon = AppVectorIcons.Video,
                        selected = mediaType == MediaType.VIDEO,
                        gradient = listOf(BrandCyan, BrandBlue),
                        onClick = { onMediaTypeChange(MediaType.VIDEO) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeCardButton(
                        label = "Nhạc",
                        icon = AppVectorIcons.Music,
                        selected = mediaType == MediaType.AUDIO,
                        gradient = listOf(BrandViolet, BrandPink),
                        onClick = { onMediaTypeChange(MediaType.AUDIO) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeCardButton(
                        label = "Ảnh",
                        icon = AppVectorIcons.Image,
                        selected = mediaType == MediaType.IMAGE,
                        gradient = listOf(BrandEmerald, BrandCyan),
                        onClick = { onMediaTypeChange(MediaType.IMAGE) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Quality / Audio Format / Image tip selector
                when (mediaType) {
                    MediaType.VIDEO -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoQuality.entries.forEach { quality ->
                                FilterChip(
                                    selected = videoQuality == quality,
                                    onClick = { onVideoQualityChange(quality) },
                                    label = { Text(quality.label, fontWeight = FontWeight.Medium) }
                                )
                            }
                        }
                    }

                    MediaType.AUDIO -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AudioFormat.entries.forEach { format ->
                                FilterChip(
                                    selected = audioFormat == format,
                                    onClick = { onAudioFormatChange(format) },
                                    label = { Text(format.label, fontWeight = FontWeight.Medium) }
                                )
                            }
                        }
                        Text(
                            text = "Tải thẳng luồng âm thanh chất lượng gốc (M4A / MP3 TikTok) không nén lại, giúp app siêu nhẹ ~25 MB.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    MediaType.IMAGE -> {
                        Text(
                            text = "Hỗ trợ tải ảnh trực tiếp, bài nhiều ảnh trên X, TikTok Photo, Instagram, Threads, Facebook & ảnh bìa YouTube.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Primary Action Button
        if (isRunning) {
            Button(
                onClick = onCancelDownload,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Default.Close, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Hủy tải xuống", fontWeight = FontWeight.Bold)
            }
        } else {
            val canStart = (isEngineReady || mediaType == MediaType.IMAGE) && urlInput.isNotBlank()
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(btnBrush)
                    .clickable(enabled = canStart, onClick = onStartDownload),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isEngineReady && mediaType != MediaType.IMAGE && engineState is EngineState.Initializing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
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
                            tint = if (canStart) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when (mediaType) {
                                MediaType.VIDEO -> "Tải Video ngay"
                                MediaType.AUDIO -> "Tải Nhạc ngay"
                                MediaType.IMAGE -> "Tải Ảnh ngay"
                            },
                            color = if (canStart) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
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

        // Live Progress / Result Card
        DownloadStatusCard(
            state = downloadState,
            onOpenLibrary = onOpenLibrary
        )

        // Compact Options Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                OptionSwitchRow(
                    title = "Tải nhanh đa luồng",
                    subtitle = "Tải song song nhiều phân đoạn video",
                    checked = fastMode,
                    onCheckedChange = onFastModeChange
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                OptionSwitchRow(
                    title = "Dùng Cookie đã lưu",
                    subtitle = if (hasCookies) "Đã sẵn sàng cho FB / IG / Threads / X" else "Chưa lưu cookie (vào Cài đặt để đăng nhập)",
                    checked = useCookies,
                    onCheckedChange = onUseCookiesChange
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                OptionSwitchRow(
                    title = "Tải cả Playlist / Album",
                    subtitle = "Tắt để chỉ tải 1 video duy nhất",
                    checked = downloadPlaylist,
                    onCheckedChange = onDownloadPlaylistChange
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppVectorIcons.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    val saveDesc = if (storageSettings.mode == StorageMode.CUSTOM && !storageSettings.customDisplayPath.isNullOrBlank()) {
                        "Lưu tại: ${storageSettings.customDisplayPath}"
                    } else {
                        "Lưu tự động: Movies / Music / Pictures → DownloadAll"
                    }
                    Text(
                        text = saveDesc,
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

@Composable
private fun LinkPreviewCard(
    detectedPlatform: DetectedPlatform?,
    sourceLabel: String,
    wasFromExternalShare: Boolean,
    preview: LinkPreviewInfo?,
    isLoading: Boolean
) {
    val badgeColors = detectedPlatform?.colors ?: listOf(BrandBlue, BrandViolet)
    val badgeChar = detectedPlatform?.badgeText ?: "🌐"

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Prominent Source App Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(badgeColors))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = badgeChar, color = Color.White, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (wasFromExternalShare) "Chia sẻ từ $sourceLabel" else "Nguồn: $sourceLabel",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }

            // Thumbnail + Title Row
            val thumbBitmap = preview?.thumbnail
            if (thumbBitmap != null || !preview?.title.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (thumbBitmap != null) {
                        Image(
                            bitmap = thumbBitmap.asImageBitmap(),
                            contentDescription = "Ảnh xem trước",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(104.dp)
                                .aspectRatio(16f / 10f)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = preview?.title ?: "Đã sẵn sàng tải từ $sourceLabel",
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
private fun ModeCardButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    gradient: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(
                if (selected) Brush.horizontalGradient(gradient)
                else Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    )
                )
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium
            )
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
            .padding(vertical = 4.dp),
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
    onOpenLibrary: () -> Unit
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
                        Button(
                            onClick = onOpenLibrary,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Xem trong Đã tải")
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
                            "Mẹo: Với link Facebook / Instagram / Threads / X, hãy vào Cài đặt → Đăng nhập Cookie hoặc cập nhật yt-dlp.",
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
