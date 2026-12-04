package com.congdu.downloadall.data

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Zero-overhead native Android MediaMuxer that losslessly merges a separate MP4 video stream
 * and M4A audio stream into a single playable MP4 — eliminating the 27MB FFmpeg dependency!
 */
object AndroidMediaMuxer {

    fun muxVideoAndAudio(videoFile: File, audioFile: File, outputFile: File): Boolean {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        return try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            val videoTrackIdx = findTrackIndex(videoExtractor, "video/")
            if (videoTrackIdx < 0) return false
            videoExtractor.selectTrack(videoTrackIdx)
            val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)

            audioExtractor.setDataSource(audioFile.absolutePath)
            val audioTrackIdx = findTrackIndex(audioExtractor, "audio/")
            if (audioTrackIdx < 0) return false
            audioExtractor.selectTrack(audioTrackIdx)
            val audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideoTrack = muxer.addTrack(videoFormat)
            val outAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()
            muxerStarted = true

            val buffer = ByteBuffer.allocateDirect(1024 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()

            copySamples(videoExtractor, muxer, outVideoTrack, buffer, bufferInfo)
            copySamples(audioExtractor, muxer, outAudioTrack, buffer, bufferInfo)

            true
        } catch (t: Throwable) {
            runCatching { outputFile.delete() }
            false
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            if (muxer != null) {
                if (muxerStarted) {
                    runCatching { muxer.stop() }
                }
                runCatching { muxer.release() }
            }
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }

    private fun copySamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        outTrackIndex: Int,
        buffer: ByteBuffer,
        bufferInfo: MediaCodec.BufferInfo
    ) {
        var lastPtsUs = -1L
        while (true) {
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break

            val rawPts = extractor.sampleTime
            val safePts = if (rawPts < 0L) {
                if (lastPtsUs < 0L) 0L else lastPtsUs + 1L
            } else if (lastPtsUs >= 0L && rawPts < lastPtsUs) {
                lastPtsUs
            } else {
                rawPts
            }
            lastPtsUs = safePts

            bufferInfo.offset = 0
            bufferInfo.size = sampleSize
            bufferInfo.presentationTimeUs = safePts
            bufferInfo.flags = convertFlags(extractor.sampleFlags)

            muxer.writeSampleData(outTrackIndex, buffer, bufferInfo)
            extractor.advance()
        }
    }

    private fun convertFlags(extractorFlags: Int): Int {
        var flags = 0
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return flags
    }
}
