package com.congdu.downloadall.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

object MediaExporter {

    private const val SUBFOLDER = "DownloadAll"

    private val audioExtensions = setOf("mp3", "m4a", "opus", "ogg", "flac", "wav", "aac")
    private val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "3gp", "avi")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")
    private val ignoredExtensions = setOf("part", "ytdl", "temp", "description", "json")

    fun exportStagingFiles(
        context: Context,
        stagingDir: File,
        preferredMediaType: MediaType
    ): List<String> {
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
                ext in imageExtensions || preferredMediaType == MediaType.IMAGE -> SavedMediaKind.IMAGE
                ext in audioExtensions || (preferredMediaType == MediaType.AUDIO && ext !in videoExtensions) -> SavedMediaKind.AUDIO
                else -> SavedMediaKind.VIDEO
            }
            val mimeType = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(ext)
                ?: when (kind) {
                    SavedMediaKind.IMAGE -> "image/jpeg"
                    SavedMediaKind.AUDIO -> "audio/*"
                    SavedMediaKind.VIDEO -> "video/mp4"
                }

            val savedName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToMediaStoreQ(context, file, kind, mimeType)
            } else {
                saveToLegacyPublicDir(context, file, kind, mimeType)
            }

            if (savedName != null) {
                exportedNames.add(savedName)
            }
        }
        return exportedNames
    }

    private fun saveToMediaStoreQ(
        context: Context,
        sourceFile: File,
        kind: SavedMediaKind,
        mimeType: String
    ): String? {
        val resolver = context.contentResolver
        val (collection, relativePath) = when (kind) {
            SavedMediaKind.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                "${Environment.DIRECTORY_PICTURES}/$SUBFOLDER"
            SavedMediaKind.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                "${Environment.DIRECTORY_MUSIC}/$SUBFOLDER"
            SavedMediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                "${Environment.DIRECTORY_MOVIES}/$SUBFOLDER"
        }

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
    private fun saveToLegacyPublicDir(
        context: Context,
        sourceFile: File,
        kind: SavedMediaKind,
        mimeType: String
    ): String? {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            when (kind) {
                SavedMediaKind.IMAGE -> Environment.DIRECTORY_PICTURES
                SavedMediaKind.AUDIO -> Environment.DIRECTORY_MUSIC
                SavedMediaKind.VIDEO -> Environment.DIRECTORY_MOVIES
            }
        )
        val targetDir = File(baseDir, SUBFOLDER).apply { mkdirs() }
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

    fun loadDownloadedItems(context: Context): List<DownloadedMediaItem> {
        val items = mutableListOf<DownloadedMediaItem>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            items += queryMediaStore(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, SavedMediaKind.VIDEO)
            items += queryMediaStore(context, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, SavedMediaKind.AUDIO)
            items += queryMediaStore(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, SavedMediaKind.IMAGE)
        } else {
            items += loadLegacyDir(context, SavedMediaKind.VIDEO)
            items += loadLegacyDir(context, SavedMediaKind.AUDIO)
            items += loadLegacyDir(context, SavedMediaKind.IMAGE)
        }
        return items.sortedByDescending { it.dateAddedSeconds }
    }

    private fun queryMediaStore(
        context: Context,
        collection: Uri,
        kind: SavedMediaKind
    ): List<DownloadedMediaItem> {
        val result = mutableListOf<DownloadedMediaItem>()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("%$SUBFOLDER%")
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

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val defaultMime = when (kind) {
                        SavedMediaKind.IMAGE -> "image/*"
                        SavedMediaKind.AUDIO -> "audio/*"
                        SavedMediaKind.VIDEO -> "video/*"
                    }
                    result.add(
                        DownloadedMediaItem(
                            uri = uri,
                            displayName = cursor.getString(nameCol) ?: "Media",
                            sizeBytes = cursor.getLong(sizeCol),
                            dateAddedSeconds = cursor.getLong(dateCol),
                            kind = kind,
                            mimeType = cursor.getString(mimeCol) ?: defaultMime
                        )
                    )
                }
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun loadLegacyDir(context: Context, kind: SavedMediaKind): List<DownloadedMediaItem> {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            when (kind) {
                SavedMediaKind.IMAGE -> Environment.DIRECTORY_PICTURES
                SavedMediaKind.AUDIO -> Environment.DIRECTORY_MUSIC
                SavedMediaKind.VIDEO -> Environment.DIRECTORY_MOVIES
            }
        )
        val targetDir = File(baseDir, SUBFOLDER)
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
            context.contentResolver.delete(item.uri, null, null) > 0
        }.getOrDefault(false)
    }
}
