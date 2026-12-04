package com.congdu.downloadall.data

import android.net.Uri

enum class MediaType(val label: String) {
    VIDEO("Video"),
    AUDIO("Nhạc"),
    IMAGE("Ảnh")
}

enum class SavedMediaKind {
    VIDEO,
    AUDIO,
    IMAGE
}

enum class VideoQuality(val label: String, val formatSpec: String) {
    BEST("Tốt nhất", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"),
    Q4K("4K (2160p)", "bestvideo[height<=2160][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=2160]+bestaudio/best[height<=2160]/best"),
    Q2K("2K (1440p)", "bestvideo[height<=1440][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1440]+bestaudio/best[height<=1440]/best"),
    Q1080("1080p", "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1080]+bestaudio/best[height<=1080]/best"),
    Q720("720p", "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=720]+bestaudio/best[height<=720]/best"),
    Q480("480p", "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=480]+bestaudio/best[height<=480]/best")
}

enum class AudioFormat(val label: String, val ytDlpValue: String) {
    FLAC("FLAC (Lossless)", "flac"),
    WAV("WAV (Lossless)", "wav"),
    MP3("MP3 (320k)", "mp3"),
    M4A("M4A (Gốc)", "m4a")
}

data class DownloadRequestConfig(
    val url: String,
    val mediaType: MediaType = MediaType.VIDEO,
    val videoQuality: VideoQuality = VideoQuality.BEST,
    val audioFormat: AudioFormat = AudioFormat.MP3,
    val downloadPlaylist: Boolean = false,
    val useAria2c: Boolean = true,
    val useCookies: Boolean = true
)

sealed interface DownloadTaskState {
    data object Idle : DownloadTaskState
    data class Running(
        val url: String,
        val progress: Float,
        val etaSeconds: Long,
        val statusLine: String
    ) : DownloadTaskState

    data class Success(
        val fileCount: Int,
        val summary: String
    ) : DownloadTaskState

    data class Failed(
        val message: String
    ) : DownloadTaskState

    data object Cancelled : DownloadTaskState
}

data class DownloadedMediaItem(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val dateAddedSeconds: Long,
    val kind: SavedMediaKind,
    val mimeType: String
)
