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
    private val ignoredExtensions = setOf("part", "ytdl", "temp", "webp", "jpg", "jpeg", "png", "description", "json")

    fun exportStagingFiles(context: Context, stagingDir: File, isAudioPreferred: Boolean): List<String> {
        val exportedNames = mutableListOf<String>()
        val files = stagingDir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    file.length() > 0 &&
                    file.extension.lowercase() !in ignoredExtensions &&
                    !file.name.endsWith(".part")
            }
            .orEmpty()

        for (file in files) {
            val ext = file.extension.lowercase()
            val isAudio = ext in audioExtensions || (isAudioPreferred && ext !in videoExtensions)
            val mimeType = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(ext)
                ?: if (isAudio) "audio/*" else "video/mp4"

            val savedName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToMediaStoreQ(context, file, isAudio, mimeType)
            } else {
                saveToLegacyPublicDir(context, file, isAudio, mimeType)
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
        isAudio: Boolean,
        mimeType: String
    ): String? {
        val resolver = context.contentResolver
        val (collection, relativePath) = if (isAudio) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                "${Environment.DIRECTORY_MUSIC}/$SUBFOLDER"
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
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
        isAudio: Boolean,
        mimeType: String
    ): String? {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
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
            items += queryMediaStore(
                context = context,
                collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                isAudio = false
            )
            items += queryMediaStore(
                context = context,
                collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                isAudio = true
            )
        } else {
            items += loadLegacyDir(context, isAudio = false)
            items += loadLegacyDir(context, isAudio = true)
        }
        return items.sortedByDescending { it.dateAddedSeconds }
    }

    private fun queryMediaStore(
        context: Context,
        collection: Uri,
        isAudio: Boolean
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
                    result.add(
                        DownloadedMediaItem(
                            uri = uri,
                            displayName = cursor.getString(nameCol) ?: "Media",
                            sizeBytes = cursor.getLong(sizeCol),
                            dateAddedSeconds = cursor.getLong(dateCol),
                            isAudio = isAudio,
                            mimeType = cursor.getString(mimeCol) ?: if (isAudio) "audio/*" else "video/*"
                        )
                    )
                }
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun loadLegacyDir(context: Context, isAudio: Boolean): List<DownloadedMediaItem> {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        )
        val targetDir = File(baseDir, SUBFOLDER)
        if (!targetDir.exists()) return emptyList()

        return targetDir.listFiles()
            ?.filter { it.isFile }
            ?.map { file ->
                val mime = MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(file.extension.lowercase())
                    ?: if (isAudio) "audio/*" else "video/mp4"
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
                    isAudio = isAudio,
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
