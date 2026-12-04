package com.congdu.downloadall.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

enum class StorageMode {
    AUTO,
    CUSTOM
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

    private fun formatTreeUriPath(treeUri: Uri): String = runCatching {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        when {
            docId.startsWith("primary:") -> "Bộ nhớ trong/${docId.removePrefix("primary:")}"
            docId.contains(":") -> docId.replace(":", "/")
            else -> docId
        }
    }.getOrElse { treeUri.lastPathSegment ?: "Thư mục đã chọn" }
}
