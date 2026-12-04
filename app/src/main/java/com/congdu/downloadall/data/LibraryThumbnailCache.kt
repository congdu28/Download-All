package com.congdu.downloadall.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Fast in-memory LRU thumbnail loader for Library items (Videos, Photos, and Audio tracks).
 */
object LibraryThumbnailCache {

    private val cache = LruCache<String, Bitmap>(48)

    fun cleanTrackTitle(displayName: String): String {
        return displayName
            .substringBeforeLast('.')
            .replace(Regex("""\s*\[[a-zA-Z0-9_-]{6,22}]$"""), "")
            .trim()
            .ifBlank { displayName }
    }

    suspend fun loadThumbnail(context: Context, item: DownloadedMediaItem): Bitmap? {
        val key = item.uri.toString()
        cache.get(key)?.let { return it }

        val loaded = withContext(Dispatchers.IO) {
            when (item.kind) {
                SavedMediaKind.IMAGE -> loadImageThumb(context, item)
                SavedMediaKind.VIDEO -> loadVideoThumb(context, item)
                SavedMediaKind.AUDIO -> loadAudioThumb(context, item)
            }
        }
        if (loaded != null) {
            cache.put(key, loaded)
        }
        return loaded
    }

    private fun loadImageThumb(context: Context, item: DownloadedMediaItem): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.contentResolver.loadThumbnail(item.uri, Size(180, 180), null) }.getOrNull()?.let {
                return it
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 200 || bounds.outHeight / sample > 200) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()

    private fun loadVideoThumb(context: Context, item: DownloadedMediaItem): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.contentResolver.loadThumbnail(item.uri, Size(200, 200), null) }.getOrNull()?.let {
                return it
            }
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, item.uri)
            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private fun loadAudioThumb(context: Context, item: DownloadedMediaItem): Bitmap? = runCatching {
        // 1. Check cached YouTube thumbnail first (fast disk hit!)
        val idMatch = Regex("""\[([a-zA-Z0-9_-]{11})]""").find(item.displayName)
        if (idMatch != null) {
            val cacheFile = File(File(context.filesDir, "track_thumbs"), "${idMatch.groupValues[1]}.jpg")
            if (cacheFile.exists() && cacheFile.length() > 1024) {
                return decodeSmall(cacheFile.readBytes())
            }
        }
        // 2. Check embedded artwork inside the audio file
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, item.uri)
            retriever.embeddedPicture?.let { decodeSmall(it) }
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private fun decodeSmall(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 200) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
