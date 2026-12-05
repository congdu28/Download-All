package com.congdu.downloadall.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min

data class MediaTechInfo(
    val durationMs: Long = 0L,
    val qualityTag: String? = null
)

/**
 * Fast in-memory LRU thumbnail & technical quality metadata loader for Library items.
 */
object LibraryThumbnailCache {

    // Byte-aware LRU cache capped at 12 MB (prevents OOM even with 4K video frames!)
    private val cache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val techInfoCache = LruCache<String, MediaTechInfo>(160)

    // Cap concurrent MediaMetadataRetriever/video frame decodes to 2 so fast scrolling never spikes CPU/thermals
    private val decodeSemaphore = Semaphore(permits = 2)

    fun evict(uriString: String) {
        cache.remove(uriString)
        techInfoCache.remove(uriString)
    }

    fun cleanTrackTitle(displayName: String): String {
        return displayName
            .substringBeforeLast('.')
            .replace(Regex("""\s*\[[a-zA-Z0-9_-]{6,22}]$"""), "")
            .trim()
            .ifBlank { displayName }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSec = durationMs / 1000L
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, mins, secs)
        } else {
            "%02d:%02d".format(mins, secs)
        }
    }

    suspend fun resolveTechInfo(context: Context, item: DownloadedMediaItem): MediaTechInfo {
        val key = item.uri.toString()
        techInfoCache.get(key)?.let { return it }

        val info = decodeSemaphore.withPermit {
            techInfoCache.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                when (item.kind) {
                    SavedMediaKind.IMAGE -> extractImageQuality(context, item)
                    SavedMediaKind.VIDEO -> extractVideoTechInfo(context, item)
                    SavedMediaKind.AUDIO -> extractAudioTechInfo(context, item)
                }
            }
        }
        techInfoCache.put(key, info)
        return info
    }

    private fun extractImageQuality(context: Context, item: DownloadedMediaItem): MediaTechInfo = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        val tag = when {
            maxDim >= 3840 -> "4K"
            maxDim >= 2048 -> "2K"
            maxDim >= 1080 -> "Full HD"
            maxDim >= 720 -> "HD"
            maxDim > 0 -> "${bounds.outWidth}×${bounds.outHeight}"
            else -> null
        }
        MediaTechInfo(durationMs = 0L, qualityTag = tag)
    }.getOrDefault(MediaTechInfo())

    private fun extractVideoTechInfo(context: Context, item: DownloadedMediaItem): MediaTechInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, item.uri)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: item.durationMs
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            // Use short edge so vertical 1080x1920 TikTok/Shorts properly show "1080p"!
            val shortEdge = if (w > 0 && h > 0) min(w, h) else maxOf(w, h)
            val tag = when {
                shortEdge >= 2100 -> "4K"
                shortEdge >= 1400 -> "2K"
                shortEdge >= 1000 -> "1080p"
                shortEdge >= 700 -> "720p"
                shortEdge >= 460 -> "480p"
                shortEdge >= 320 -> "360p"
                shortEdge > 0 -> "${shortEdge}p"
                else -> null
            }
            MediaTechInfo(durationMs = dur.coerceAtLeast(0L), qualityTag = tag)
        } catch (_: Throwable) {
            MediaTechInfo(durationMs = item.durationMs, qualityTag = null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractAudioTechInfo(context: Context, item: DownloadedMediaItem): MediaTechInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, item.uri)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: item.durationMs
            val rawBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            val kbps = when {
                rawBitrate > 0L -> (rawBitrate / 1000L).toInt()
                dur > 1000L && item.sizeBytes > 0L -> ((item.sizeBytes * 8L) / dur).toInt()
                else -> 0
            }
            val tag = when {
                kbps >= 600 -> "Lossless"
                kbps >= 290 -> "320k"
                kbps >= 220 -> "256k"
                kbps >= 180 -> "192k"
                kbps >= 140 -> "160k"
                kbps >= 110 -> "128k"
                kbps >= 80 -> "96k"
                kbps > 0 -> "${kbps}k"
                else -> null
            }
            MediaTechInfo(durationMs = dur.coerceAtLeast(0L), qualityTag = tag)
        } catch (_: Throwable) {
            val kbps = if (item.durationMs > 1000L && item.sizeBytes > 0L) {
                ((item.sizeBytes * 8L) / item.durationMs).toInt()
            } else 0
            val fallbackTag = if (kbps > 0) "${kbps}k" else null
            MediaTechInfo(durationMs = item.durationMs, qualityTag = fallbackTag)
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun loadThumbnail(context: Context, item: DownloadedMediaItem): Bitmap? {
        val key = item.uri.toString()
        cache.get(key)?.let { return it }

        val loaded = decodeSemaphore.withPermit {
            cache.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                when (item.kind) {
                    SavedMediaKind.IMAGE -> loadImageThumb(context, item)
                    SavedMediaKind.VIDEO -> loadVideoThumb(context, item)
                    SavedMediaKind.AUDIO -> loadAudioThumb(context, item)
                }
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 240)
            } else {
                val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null && (frame.width > 240 || frame.height > 240)) {
                    val ratio = minOf(240f / frame.width, 240f / frame.height)
                    val scaled = Bitmap.createScaledBitmap(
                        frame,
                        (frame.width * ratio).toInt().coerceAtLeast(1),
                        (frame.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== frame) frame.recycle()
                    scaled
                } else frame
            }
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private fun loadAudioThumb(context: Context, item: DownloadedMediaItem): Bitmap? = runCatching {
        val idMatch = Regex("""\[([a-zA-Z0-9_-]{11})]""").find(item.displayName)
        if (idMatch != null) {
            val cacheFile = File(File(context.filesDir, "track_thumbs"), "${idMatch.groupValues[1]}.jpg")
            if (cacheFile.exists() && cacheFile.length() > 1024) {
                return decodeSmall(cacheFile.readBytes())
            }
        }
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
