package com.congdu.downloadall.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

object MediaExporter {

    private const val ROOT_DOWNLOAD_FOLDER = "Download All"
    private const val LEGACY_SUBFOLDER = "DownloadAll"

    private val audioExtensions = setOf("mp3", "m4a", "opus", "ogg", "flac", "wav", "aac")
    private val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "3gp", "avi")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")
    private val ignoredExtensions = setOf("part", "ytdl", "temp", "description", "json")

    private fun subFolderNameFor(kind: SavedMediaKind): String = when (kind) {
        SavedMediaKind.VIDEO -> "Videos"
        SavedMediaKind.AUDIO -> "Musics"
        SavedMediaKind.IMAGE -> "Images"
    }

    fun exportStagingFiles(
        context: Context,
        stagingDir: File,
        preferredMediaType: MediaType
    ): List<String> {
        val storage = AppPreferences.getStorageSettings(context)
        val exportedNames = mutableListOf<String>()
        val files = stagingDir.listFiles()
            ?.filter { file ->
                val ext = file.extension.lowercase()
                val isIgnored = ext in ignoredExtensions || file.name.endsWith(".part")
                val skipThumbForVideoAudio = preferredMediaType != MediaType.IMAGE && ext in imageExtensions
                file.isFile && file.length() > 0 && !isIgnored && !skipThumbForVideoAudio
            }
            .orEmpty()

        for (file in files) {
            val ext = file.extension.lowercase()
            val kind = when {
                preferredMediaType == MediaType.IMAGE || ext in imageExtensions -> SavedMediaKind.IMAGE
                // CRITICAL: When user explicitly downloads Audio, ALWAYS save as Audio (even if YouTube Opus is in a .webm container!)
                preferredMediaType == MediaType.AUDIO -> SavedMediaKind.AUDIO
                ext in audioExtensions -> SavedMediaKind.AUDIO
                else -> SavedMediaKind.VIDEO
            }
            val mimeType = when {
                kind == SavedMediaKind.AUDIO && ext == "webm" -> "audio/webm"
                kind == SavedMediaKind.AUDIO && ext == "m4a" -> "audio/mp4"
                kind == SavedMediaKind.AUDIO && ext == "mp3" -> "audio/mpeg"
                kind == SavedMediaKind.AUDIO && ext == "opus" -> "audio/ogg"
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                    ?: when (kind) {
                        SavedMediaKind.IMAGE -> "image/jpeg"
                        SavedMediaKind.AUDIO -> "audio/mp4"
                        SavedMediaKind.VIDEO -> "video/mp4"
                    }
            }

            var savedName: String? = null
            if (storage.mode == StorageMode.CUSTOM && storage.customTreeUri != null) {
                savedName = saveToCustomTree(context, storage.customTreeUri, file, mimeType)
            }

            if (savedName == null) {
                savedName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    saveToMediaStoreDownloadsQ(context, file, kind, mimeType)
                } else {
                    saveToLegacyDownloadsDir(context, file, kind, mimeType)
                }
            }

            if (savedName != null) {
                exportedNames.add(savedName)
            }
        }
        return exportedNames
    }

    private fun saveToCustomTree(
        context: Context,
        treeUri: Uri,
        sourceFile: File,
        mimeType: String
    ): String? = runCatching {
        val resolver = context.contentResolver
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri)
        )
        val createdUri = DocumentsContract.createDocument(
            resolver,
            parentDocUri,
            mimeType,
            sourceFile.name
        ) ?: return null

        resolver.openOutputStream(createdUri)?.use { out ->
            sourceFile.inputStream().use { input ->
                input.copyTo(out)
            }
        } ?: return null

        sourceFile.name
    }.getOrNull()

    /**
     * Android 10+ (Scoped Storage): Saves cleanly into
     * Download/Download All/Videos, Download/Download All/Musics, Download/Download All/Images
     */
    private fun saveToMediaStoreDownloadsQ(
        context: Context,
        sourceFile: File,
        kind: SavedMediaKind,
        mimeType: String
    ): String? {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$ROOT_DOWNLOAD_FOLDER/${subFolderNameFor(kind)}"

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, sourceFile.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = resolver.insert(collection, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            }
            val doneValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)
            sourceFile.name
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun saveToLegacyDownloadsDir(
        context: Context,
        sourceFile: File,
        kind: SavedMediaKind,
        mimeType: String
    ): String? {
        val downloadsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val targetDir = File(downloadsRoot, "$ROOT_DOWNLOAD_FOLDER/${subFolderNameFor(kind)}").apply { mkdirs() }
        val targetFile = File(targetDir, sourceFile.name)
        return try {
            sourceFile.copyTo(targetFile, overwrite = true)
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(mimeType),
                null
            )
            targetFile.name
        } catch (e: Exception) {
            null
        }
    }

    fun hasDeviceAudioPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun loadDownloadedItems(
        context: Context,
        includeDeviceAudio: Boolean = AppPreferences.isIncludeDeviceAudioEnabled(context)
    ): List<DownloadedMediaItem> {
        val items = mutableListOf<DownloadedMediaItem>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // New primary location: Download/Download All/{Videos, Musics, Images}
            items += queryDownloadsCollectionQ(context)
            // Keep backward compatibility with previously downloaded files in Movies/Music/Pictures/DownloadAll
            items += queryLegacyMediaStoreQ(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, SavedMediaKind.VIDEO)
            items += queryLegacyMediaStoreQ(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, SavedMediaKind.AUDIO)
            items += queryLegacyMediaStoreQ(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, SavedMediaKind.IMAGE)
        } else {
            items += loadLegacyDownloadAllDir(context, SavedMediaKind.VIDEO)
            items += loadLegacyDownloadAllDir(context, SavedMediaKind.AUDIO)
            items += loadLegacyDownloadAllDir(context, SavedMediaKind.IMAGE)
            items += loadOldLegacyPublicDir(context, SavedMediaKind.VIDEO)
            items += loadOldLegacyPublicDir(context, SavedMediaKind.AUDIO)
            items += loadOldLegacyPublicDir(context, SavedMediaKind.IMAGE)
        }

        val storage = AppPreferences.getStorageSettings(context)
        if (storage.customTreeUri != null) {
            items += queryCustomTree(context, storage.customTreeUri)
        }

        if (includeDeviceAudio && hasDeviceAudioPermission(context)) {
            items += queryDeviceAudioItems(context)
        }

        return items
            .distinctBy { "${it.displayName}_${it.sizeBytes}" }
            .sortedByDescending { it.dateAddedSeconds }
    }

    private fun queryDeviceAudioItems(context: Context): List<DownloadedMediaItem> {
        val result = mutableListOf<DownloadedMediaItem>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DURATION
        )
        // Include real music tracks and audio files >= 15s & >= 64 KB (excludes tiny system notification tones)
        val selection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 15000) AND ${MediaStore.Audio.Media.SIZE} >= 65536"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "Audio"
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val mime = cursor.getString(mimeCol).orEmpty()
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val uri = ContentUris.withAppendedId(collection, id)
                    result.add(
                        DownloadedMediaItem(
                            uri = uri,
                            displayName = name,
                            sizeBytes = size,
                            dateAddedSeconds = cursor.getLong(dateCol),
                            kind = SavedMediaKind.AUDIO,
                            mimeType = mime.ifBlank { "audio/*" },
                            durationMs = durationMs,
                            isFromDevice = true
                        )
                    )
                }
            }
        }
        return result
    }

    private fun queryDownloadsCollectionQ(context: Context): List<DownloadedMediaItem> {
        val result = mutableListOf<DownloadedMediaItem>()
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DURATION
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("%$ROOT_DOWNLOAD_FOLDER/%")
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val pathCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val durCol = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "Media"
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val mime = cursor.getString(mimeCol).orEmpty()
                    val relPath = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
                    val ext = name.substringAfterLast('.', "").lowercase()

                    val kind = when {
                        relPath.contains("/Musics", ignoreCase = true) -> SavedMediaKind.AUDIO
                        relPath.contains("/Images", ignoreCase = true) -> SavedMediaKind.IMAGE
                        relPath.contains("/Videos", ignoreCase = true) -> SavedMediaKind.VIDEO
                        mime.startsWith("image/") || ext in imageExtensions -> SavedMediaKind.IMAGE
                        mime.startsWith("audio/") || ext in audioExtensions -> SavedMediaKind.AUDIO
                        mime.startsWith("video/") || ext in videoExtensions -> SavedMediaKind.VIDEO
                        else -> continue
                    }
                    val defaultMime = when (kind) {
                        SavedMediaKind.IMAGE -> "image/*"
                        SavedMediaKind.AUDIO -> "audio/*"
                        SavedMediaKind.VIDEO -> "video/*"
                    }
                    val uri = ContentUris.withAppendedId(collection, id)
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L

                    result.add(
                        DownloadedMediaItem(
                            uri = uri,
                            displayName = name,
                            sizeBytes = size,
                            dateAddedSeconds = cursor.getLong(dateCol),
                            kind = kind,
                            mimeType = mime.ifBlank { defaultMime },
                            durationMs = durationMs
                        )
                    )
                }
            }
        }
        return result
    }

    private fun queryCustomTree(context: Context, treeUri: Uri): List<DownloadedMediaItem> = runCatching {
        val result = mutableListOf<DownloadedMediaItem>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri)
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (cursor.moveToNext()) {
                val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "Media" else "Media"
                val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue

                val ext = name.substringAfterLast('.', "").lowercase()
                val kind = when {
                    mime.startsWith("image/") || ext in imageExtensions -> SavedMediaKind.IMAGE
                    mime.startsWith("audio/") || ext in audioExtensions -> SavedMediaKind.AUDIO
                    mime.startsWith("video/") || ext in videoExtensions -> SavedMediaKind.VIDEO
                    else -> continue
                }

                val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                val lastModSec = if (modCol >= 0) cursor.getLong(modCol) / 1000L else 0L
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

                result.add(
                    DownloadedMediaItem(
                        uri = docUri,
                        displayName = name,
                        sizeBytes = size,
                        dateAddedSeconds = lastModSec,
                        kind = kind,
                        mimeType = mime.ifBlank {
                            when (kind) {
                                SavedMediaKind.IMAGE -> "image/*"
                                SavedMediaKind.AUDIO -> "audio/*"
                                SavedMediaKind.VIDEO -> "video/*"
                            }
                        }
                    )
                )
            }
        }
        result
    }.getOrDefault(emptyList())

    private fun queryLegacyMediaStoreQ(
        context: Context,
        collection: Uri,
        kind: SavedMediaKind
    ): List<DownloadedMediaItem> {
        val result = mutableListOf<DownloadedMediaItem>()
        val projection = if (kind == SavedMediaKind.IMAGE) {
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.RELATIVE_PATH
            )
        } else {
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.DURATION
            )
        }
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("%$LEGACY_SUBFOLDER%")
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val durCol = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val defaultMime = when (kind) {
                        SavedMediaKind.IMAGE -> "image/*"
                        SavedMediaKind.AUDIO -> "audio/*"
                        SavedMediaKind.VIDEO -> "video/*"
                    }
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    result.add(
                        DownloadedMediaItem(
                            uri = uri,
                            displayName = cursor.getString(nameCol) ?: "Media",
                            sizeBytes = cursor.getLong(sizeCol),
                            dateAddedSeconds = cursor.getLong(dateCol),
                            kind = kind,
                            mimeType = cursor.getString(mimeCol) ?: defaultMime,
                            durationMs = durationMs
                        )
                    )
                }
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun loadLegacyDownloadAllDir(context: Context, kind: SavedMediaKind): List<DownloadedMediaItem> {
        val downloadsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val targetDir = File(downloadsRoot, "$ROOT_DOWNLOAD_FOLDER/${subFolderNameFor(kind)}")
        return listLegacyFiles(context, targetDir, kind)
    }

    @Suppress("DEPRECATION")
    private fun loadOldLegacyPublicDir(context: Context, kind: SavedMediaKind): List<DownloadedMediaItem> {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            when (kind) {
                SavedMediaKind.IMAGE -> Environment.DIRECTORY_PICTURES
                SavedMediaKind.AUDIO -> Environment.DIRECTORY_MUSIC
                SavedMediaKind.VIDEO -> Environment.DIRECTORY_MOVIES
            }
        )
        return listLegacyFiles(context, File(baseDir, LEGACY_SUBFOLDER), kind)
    }

    private fun listLegacyFiles(context: Context, targetDir: File, kind: SavedMediaKind): List<DownloadedMediaItem> {
        if (!targetDir.exists()) return emptyList()
        return targetDir.listFiles()
            ?.filter { it.isFile }
            ?.map { file ->
                val defaultMime = when (kind) {
                    SavedMediaKind.IMAGE -> "image/jpeg"
                    SavedMediaKind.AUDIO -> "audio/*"
                    SavedMediaKind.VIDEO -> "video/mp4"
                }
                val mime = MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(file.extension.lowercase())
                    ?: defaultMime
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                DownloadedMediaItem(
                    uri = uri,
                    displayName = file.name,
                    sizeBytes = file.length(),
                    dateAddedSeconds = file.lastModified() / 1000L,
                    kind = kind,
                    mimeType = mime
                )
            }
            .orEmpty()
    }

    fun deleteItem(context: Context, item: DownloadedMediaItem): Boolean {
        return runCatching {
            if (DocumentsContract.isDocumentUri(context, item.uri)) {
                DocumentsContract.deleteDocument(context.contentResolver, item.uri)
            } else {
                context.contentResolver.delete(item.uri, null, null) > 0
            }
        }.getOrDefault(false)
    }
}
