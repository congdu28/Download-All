package com.congdu.downloadall.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class StorageMode {
    AUTO,
    CUSTOM
}

enum class AppThemeMode(val label: String) {
    SYSTEM("Theo hệ thống"),
    LIGHT("Sáng"),
    DARK("Tối")
}

enum class LibrarySortMode(val label: String) {
    DATE_DESC("Mới nhất"),
    DATE_ASC("Cũ nhất"),
    NAME_ASC("Tên A–Z"),
    NAME_DESC("Tên Z–A"),
    SIZE_DESC("Dung lượng lớn"),
    SIZE_ASC("Dung lượng nhỏ")
}

data class StorageSettings(
    val mode: StorageMode = StorageMode.AUTO,
    val customTreeUri: Uri? = null,
    val customDisplayPath: String? = null
)

object AppPreferences {
    private const val PREFS_NAME = "download_all_prefs"
    private const val KEY_STORAGE_MODE = "storage_mode"
    private const val KEY_CUSTOM_URI = "custom_tree_uri"
    private const val KEY_CUSTOM_LABEL = "custom_display_path"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_INCLUDE_DEVICE_AUDIO = "include_device_audio"
    private const val KEY_LIBRARY_SORT_MODE = "library_sort_mode"
    private const val KEY_LAST_CORE_AUTO_UPDATE_MS = "last_core_auto_update_ms"
    private const val KEY_RECENT_ONLINE_TRACKS = "recent_online_tracks_json"
    private const val KEY_LYRICS_OFFSETS = "lyrics_offsets_json"

    private val _themeMode = MutableStateFlow(AppThemeMode.SYSTEM)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    fun init(context: Context) {
        _themeMode.value = loadThemeMode(context)
    }

    fun loadThemeMode(context: Context): AppThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
        return runCatching { AppThemeMode.valueOf(saved ?: AppThemeMode.SYSTEM.name) }
            .getOrDefault(AppThemeMode.SYSTEM)
    }

    fun setThemeMode(context: Context, mode: AppThemeMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.name)
            .apply()
        _themeMode.value = mode
    }

    fun getStorageSettings(context: Context): StorageSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val modeName = prefs.getString(KEY_STORAGE_MODE, StorageMode.AUTO.name)
        val mode = runCatching { StorageMode.valueOf(modeName ?: StorageMode.AUTO.name) }
            .getOrDefault(StorageMode.AUTO)
        val uriStr = prefs.getString(KEY_CUSTOM_URI, null)
        val uri = uriStr?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val label = prefs.getString(KEY_CUSTOM_LABEL, null)
        return StorageSettings(
            mode = if (mode == StorageMode.CUSTOM && uri != null) StorageMode.CUSTOM else StorageMode.AUTO,
            customTreeUri = uri,
            customDisplayPath = label
        )
    }

    fun setAutoStorage(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STORAGE_MODE, StorageMode.AUTO.name)
            .apply()
    }

    fun setCustomFolder(context: Context, treeUri: Uri): StorageSettings {
        val displayPath = formatTreeUriPath(treeUri)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STORAGE_MODE, StorageMode.CUSTOM.name)
            .putString(KEY_CUSTOM_URI, treeUri.toString())
            .putString(KEY_CUSTOM_LABEL, displayPath)
            .apply()
        return StorageSettings(
            mode = StorageMode.CUSTOM,
            customTreeUri = treeUri,
            customDisplayPath = displayPath
        )
    }

    fun isIncludeDeviceAudioEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_INCLUDE_DEVICE_AUDIO, false)
    }

    fun setIncludeDeviceAudioEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_INCLUDE_DEVICE_AUDIO, enabled)
            .apply()
    }

    fun getLibrarySortMode(context: Context): LibrarySortMode {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LIBRARY_SORT_MODE, LibrarySortMode.DATE_DESC.name)
        return runCatching { LibrarySortMode.valueOf(saved ?: LibrarySortMode.DATE_DESC.name) }
            .getOrDefault(LibrarySortMode.DATE_DESC)
    }

    fun setLibrarySortMode(context: Context, mode: LibrarySortMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIBRARY_SORT_MODE, mode.name)
            .apply()
    }

    fun getLastCoreAutoUpdateMs(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CORE_AUTO_UPDATE_MS, 0L)
    }

    fun setLastCoreAutoUpdateMs(context: Context, timestampMs: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CORE_AUTO_UPDATE_MS, timestampMs)
            .apply()
    }

    fun loadRecentOnlineTracks(context: Context): List<MediaSearchResult> = runCatching {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_ONLINE_TRACKS, null)
            ?: return emptyList()
        val arr = JSONArray(raw)
        val out = mutableListOf<MediaSearchResult>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val videoUrl = obj.optString("videoUrl")
            val title = obj.optString("title")
            if (videoUrl.isBlank() || title.isBlank()) continue
            out.add(
                MediaSearchResult(
                    id = obj.optString("id", videoUrl),
                    title = title,
                    author = obj.optString("author", "YouTube"),
                    durationText = obj.optString("durationText", ""),
                    thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                    videoUrl = videoUrl,
                    source = SearchSource.YOUTUBE,
                    isPhotoPost = false
                )
            )
        }
        out
    }.getOrDefault(emptyList())

    fun addRecentOnlineTrack(context: Context, item: MediaSearchResult): List<MediaSearchResult> {
        val current = loadRecentOnlineTracks(context)
            .filterNot { it.videoUrl == item.videoUrl || it.id == item.id }
        val updated = (listOf(item) + current).take(20)
        val arr = JSONArray()
        updated.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("author", t.author)
                    put("durationText", t.durationText)
                    put("thumbnailUrl", t.thumbnailUrl.orEmpty())
                    put("videoUrl", t.videoUrl)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_ONLINE_TRACKS, arr.toString())
            .apply()
        return updated
    }

    fun clearRecentOnlineTracks(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_RECENT_ONLINE_TRACKS)
            .apply()
    }

    fun getLyricsOffsetMs(context: Context, trackKey: String): Int = runCatching {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LYRICS_OFFSETS, null) ?: return 0
        JSONObject(raw).optInt(trackKey, 0)
    }.getOrDefault(0)

    fun setLyricsOffsetMs(context: Context, trackKey: String, offsetMs: Int) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val obj = prefs.getString(KEY_LYRICS_OFFSETS, null)
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?: JSONObject()
            if (offsetMs == 0) {
                obj.remove(trackKey)
            } else {
                // Keep map compact (max 100 entries)
                if (obj.length() >= 100 && !obj.has(trackKey)) {
                    obj.keys().takeIf { it.hasNext() }?.next()?.let { obj.remove(it) }
                }
                obj.put(trackKey, offsetMs)
            }
            prefs.edit().putString(KEY_LYRICS_OFFSETS, obj.toString()).apply()
        }
    }

    private fun formatTreeUriPath(treeUri: Uri): String = runCatching {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        when {
            docId.startsWith("primary:") -> "Bộ nhớ trong/${docId.removePrefix("primary:")}"
            docId.contains(":") -> docId.replace(":", "/")
            else -> docId
        }
    }.getOrElse { treeUri.lastPathSegment ?: "Thư mục đã chọn" }
}
