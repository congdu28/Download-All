package com.congdu.downloadall.ui

import android.content.Intent
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VideoLibrary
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.congdu.downloadall.data.AudioFormat
import com.congdu.downloadall.data.CookiePlatform
import com.congdu.downloadall.data.CookieStorage
import com.congdu.downloadall.data.DownloadRequestConfig
import com.congdu.downloadall.data.DownloadTaskState
import com.congdu.downloadall.data.DownloadedMediaItem
import com.congdu.downloadall.data.MediaExporter
import com.congdu.downloadall.data.MediaType
import com.congdu.downloadall.data.VideoQuality
import com.congdu.downloadall.service.DownloadService
import com.congdu.downloadall.service.DownloadStateHolder
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    incomingUrl: String?,
    onConsumeIncomingUrl: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var urlInput by remember { mutableStateOf("") }
    var mediaType by remember { mutableStateOf(MediaType.VIDEO) }
    var videoQuality by remember { mutableStateOf(VideoQuality.BEST) }
    var audioFormat by remember { mutableStateOf(AudioFormat.MP3) }
    var downloadPlaylist by remember { mutableStateOf(false) }
    var useAria2c by remember { mutableStateOf(true) }
    var useCookies by remember { mutableStateOf(true) }

    val engineState by DownloadAllApp.engineState.collectAsStateWithLifecycle()
    val downloadState by DownloadStateHolder.state.collectAsStateWithLifecycle()
    val libraryRefreshSignal by DownloadStateHolder.libraryRefreshSignal.collectAsStateWithLifecycle()

    var libraryItems by remember { mutableStateOf<List<DownloadedMediaItem>>(emptyList()) }
    var savedCookieDomains by remember { mutableStateOf(CookieStorage.getSavedDomains(context)) }
    var activeCookiePlatform by remember { mutableStateOf<CookiePlatform?>(null) }

    LaunchedEffect(incomingUrl) {
        if (!incomingUrl.isNullOrBlank()) {
            urlInput = incomingUrl
            selectedTab = 0
            onConsumeIncomingUrl()
        }
    }

    LaunchedEffect(selectedTab, libraryRefreshSignal) {
        if (selectedTab == 1 || libraryRefreshSignal > 0L) {
            libraryItems = withContext(Dispatchers.IO) {
                MediaExporter.loadDownloadedItems(context)
            }
        }
    }

    activeCookiePlatform?.let { platform ->
        CookieLoginDialog(
            platform = platform,
            onSaveCookies = {
                val count = CookieStorage.saveCookiesFromWebView(context, platform)
                savedCookieDomains = CookieStorage.getSavedDomains(context)
                activeCookiePlatform = null
                Toast.makeText(
                    context,
                    if (count > 0) "Đã lưu $count cookie cho ${platform.name}" else "Chưa tìm thấy cookie, hãy đăng nhập trước",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = { activeCookiePlatform = null }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Download All", fontWeight = FontWeight.Bold)
                        val subtitle = when (val state = engineState) {
                            is EngineState.Initializing -> "Đang khởi tạo lõi yt-dlp..."
                            is EngineState.Ready -> "yt-dlp ${state.ytDlpVersion} • Sẵn sàng"
                            is EngineState.Error -> "Lỗi lõi tải"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Download, contentDescription = null) },
                    label = { Text("Tải về") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                    label = { Text("Đã tải") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Cài đặt") }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> DownloadTab(
                    urlInput = urlInput,
                    onUrlChange = { urlInput = it },
                    mediaType = mediaType,
                    onMediaTypeChange = { mediaType = it },
                    videoQuality = videoQuality,
                    onVideoQualityChange = { videoQuality = it },
                    audioFormat = audioFormat,
                    onAudioFormatChange = { audioFormat = it },
                    downloadPlaylist = downloadPlaylist,
                    onDownloadPlaylistChange = { downloadPlaylist = it },
                    useAria2c = useAria2c,
                    onUseAria2cChange = { useAria2c = it },
                    useCookies = useCookies,
                    onUseCookiesChange = { useCookies = it },
                    hasCookies = savedCookieDomains.isNotEmpty(),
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
                                    useAria2c = useAria2c,
                                    useCookies = useCookies
                                )
                            )
                        }
                    },
                    onCancelDownload = { DownloadService.cancel(context) },
                    onOpenLibrary = { selectedTab = 1 }
                )

                1 -> LibraryTab(
                    items = libraryItems,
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
                    onDeleteItem = { item ->
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) {
                                MediaExporter.deleteItem(context, item)
                            }
                            if (deleted) {
                                libraryItems = libraryItems.filterNot { it.uri == item.uri }
                                Toast.makeText(context, "Đã xóa tệp", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Không thể xóa tệp này", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )

                2 -> SettingsTab(
                    engineState = engineState,
                    savedDomains = savedCookieDomains,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadTab(
    urlInput: String,
    onUrlChange: (String) -> Unit,
    mediaType: MediaType,
    onMediaTypeChange: (MediaType) -> Unit,
    videoQuality: VideoQuality,
    onVideoQualityChange: (VideoQuality) -> Unit,
    audioFormat: AudioFormat,
    onAudioFormatChange: (AudioFormat) -> Unit,
    downloadPlaylist: Boolean,
    onDownloadPlaylistChange: (Boolean) -> Unit,
    useAria2c: Boolean,
    onUseAria2cChange: (Boolean) -> Unit,
    useCookies: Boolean,
    onUseCookiesChange: (Boolean) -> Unit,
    hasCookies: Boolean,
    engineState: EngineState,
    downloadState: DownloadTaskState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenLibrary: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val isRunning = downloadState is DownloadTaskState.Running
    val isEngineReady = engineState is EngineState.Ready

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Hỗ trợ YouTube, TikTok, Facebook, Instagram, X, Threads và 1.000+ trang web. Bạn cũng có thể bấm Chia sẻ trực tiếp từ các app đó sang Download All.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = urlInput,
            onValueChange = onUrlChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Dán link video hoặc nhạc") },
            placeholder = { Text("https://...") },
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
                        Icon(Icons.Default.ContentPaste, contentDescription = "Dán")
                    }
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = mediaType == MediaType.VIDEO,
                onClick = { onMediaTypeChange(MediaType.VIDEO) },
                label = { Text(MediaType.VIDEO.label) },
                leadingIcon = { Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = mediaType == MediaType.AUDIO,
                onClick = { onMediaTypeChange(MediaType.AUDIO) },
                label = { Text(MediaType.AUDIO.label) },
                leadingIcon = { Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.weight(1f)
            )
        }

        if (mediaType == MediaType.VIDEO) {
            Text("Chất lượng Video", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoQuality.entries.forEach { quality ->
                    FilterChip(
                        selected = videoQuality == quality,
                        onClick = { onVideoQualityChange(quality) },
                        label = { Text(quality.label) }
                    )
                }
            }
        } else {
            Text("Định dạng Nhạc", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioFormat.entries.forEach { format ->
                    FilterChip(
                        selected = audioFormat == format,
                        onClick = { onAudioFormatChange(format) },
                        label = { Text(format.label) }
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                OptionSwitchRow(
                    title = "Tăng tốc đa luồng (aria2c)",
                    subtitle = "Tải nhanh hơn với video dung lượng lớn",
                    checked = useAria2c,
                    onCheckedChange = onUseAria2cChange
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                OptionSwitchRow(
                    title = "Dùng Cookie đã lưu",
                    subtitle = if (hasCookies) "Đã có cookie cho FB/IG/Threads/X" else "Chưa lưu cookie (vào Cài đặt để đăng nhập)",
                    checked = useCookies,
                    onCheckedChange = onUseCookiesChange
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                OptionSwitchRow(
                    title = "Tải cả Playlist / Album",
                    subtitle = "Tắt để chỉ tải 1 video duy nhất",
                    checked = downloadPlaylist,
                    onCheckedChange = onDownloadPlaylistChange
                )
            }
        }

        if (isRunning) {
            Button(
                onClick = onCancelDownload,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Default.Cancel, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Hủy tải xuống", fontWeight = FontWeight.SemiBold)
            }
        } else {
            Button(
                onClick = onStartDownload,
                enabled = isEngineReady && urlInput.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (!isEngineReady && engineState is EngineState.Initializing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Đang khởi tạo...")
                } else {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Tải ngay", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        DownloadStatusCard(
            state = downloadState,
            onOpenLibrary = onOpenLibrary
        )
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
    when (state) {
        is DownloadTaskState.Idle -> Unit

        is DownloadTaskState.Running -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Đang tải xuống...", fontWeight = FontWeight.SemiBold)
                        if (state.progress >= 0f) {
                            Text("${state.progress.toInt().coerceIn(0, 100)}%", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (state.progress >= 0f) {
                        LinearProgressIndicator(
                            progress = { (state.progress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Tải thành công!", fontWeight = FontWeight.Bold)
                    }
                    Text(state.summary, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onOpenLibrary) {
                        Text("Mở mục Đã tải")
                    }
                }
            }
        }

        is DownloadTaskState.Failed -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Error,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Tải thất bại", fontWeight = FontWeight.Bold)
                    }
                    Text(state.message, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Mẹo: Nếu là link Facebook / Instagram / Threads / X, hãy vào Cài đặt -> Đăng nhập lấy Cookie hoặc cập nhật yt-dlp.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                    )
                }
            }
        }

        is DownloadTaskState.Cancelled -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Đã hủy tác vụ tải xuống.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun LibraryTab(
    items: List<DownloadedMediaItem>,
    onRefresh: () -> Unit,
    onOpenItem: (DownloadedMediaItem) -> Unit,
    onShareItem: (DownloadedMediaItem) -> Unit,
    onDeleteItem: (DownloadedMediaItem) -> Unit
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Thư viện (${items.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Lưu tại Movies/DownloadAll & Music/DownloadAll",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = "Làm mới")
            }
        }

        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Chưa có tệp nào được tải xuống",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
            ) {
                items(items, key = { it.uri.toString() }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (item.isAudio) Icons.Default.AudioFile else Icons.Default.VideoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sizeStr = Formatter.formatShortFileSize(context, item.sizeBytes)
                                val dateStr = dateFormat.format(Date(item.dateAddedSeconds * 1000L))
                                Text(
                                    text = "$sizeStr • $dateStr",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onOpenItem(item) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Mở")
                            }
                            IconButton(onClick = { onShareItem(item) }) {
                                Icon(Icons.Default.Share, contentDescription = "Chia sẻ")
                            }
                            IconButton(onClick = { onDeleteItem(item) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Xóa")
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
    savedDomains: List<String>,
    onOpenCookieLogin: (CookiePlatform) -> Unit,
    onClearCookies: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isUpdating by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // yt-dlp Update Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Cập nhật lõi yt-dlp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                val currentVer = (engineState as? EngineState.Ready)?.ytDlpVersion ?: "Chưa sẵn sàng"
                Text(
                    "Phiên bản hiện tại: $currentVer\nKhi YouTube/TikTok đổi thuật toán, chỉ cần bấm cập nhật ngay tại đây mà không cần cài lại app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        enabled = !isUpdating,
                        onClick = {
                            isUpdating = true
                            updateMessage = "Đang cập nhật bản Stable..."
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val status = YoutubeDL.getInstance().updateYoutubeDL(
                                            context.applicationContext,
                                            YoutubeDL.UpdateChannel._STABLE
                                        )
                                        val ver = YoutubeDL.getInstance().version(context.applicationContext) ?: "unknown"
                                        DownloadAllApp.updateVersion(ver)
                                        "Kết quả: ${status?.name ?: "OK"} (v$ver)"
                                    }.getOrElse { "Lỗi cập nhật: ${it.message}" }
                                }
                                updateMessage = result
                                isUpdating = false
                            }
                        }
                    ) {
                        Text("Bản Ổn định")
                    }

                    OutlinedButton(
                        enabled = !isUpdating,
                        onClick = {
                            isUpdating = true
                            updateMessage = "Đang cập nhật bản Nightly..."
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val status = YoutubeDL.getInstance().updateYoutubeDL(
                                            context.applicationContext,
                                            YoutubeDL.UpdateChannel._NIGHTLY
                                        )
                                        val ver = YoutubeDL.getInstance().version(context.applicationContext) ?: "unknown"
                                        DownloadAllApp.updateVersion(ver)
                                        "Kết quả: ${status?.name ?: "OK"} (v$ver)"
                                    }.getOrElse { "Lỗi cập nhật: ${it.message}" }
                                }
                                updateMessage = result
                                isUpdating = false
                            }
                        }
                    ) {
                        Text("Bản Nightly mới nhất")
                    }
                }

                if (isUpdating) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                updateMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // Cookie Manager Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Cookie, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Quản lý Cookie (FB / IG / Threads / X)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Đăng nhập 1 lần để tải video riêng tư, Story, Reel hoặc bài viết yêu cầu đăng nhập. Cookie chỉ lưu cục bộ trên điện thoại của bạn.",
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
                        "Đã lưu cookie cho: ${savedDomains.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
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

        Text(
            text = "Download All v${BuildConfig.VERSION_NAME} • Chạy 100% trên thiết bị, không quảng cáo",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}
