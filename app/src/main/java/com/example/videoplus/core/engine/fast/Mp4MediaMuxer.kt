package com.example.videoplus.core.engine.fast

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer

/**
 * Une pistas independientes de video H.264/HEVC y audio AAC/M4A directamente en contenedor MP4
 * utilizando `MediaMuxer` nativo de Android en cuestión de milisegundos sin iniciar Python ni FFmpeg.
 */
object Mp4MediaMuxer {

    private const val TAG = "Mp4MediaMuxer"
    private const val DEFAULT_BUFFER_BYTES = 1024 * 1024

    fun muxVideoAndAudio(
        videoFile: File,
        audioFile: File,
        outputFile: File
    ): Boolean {
        if (!videoFile.exists() || !audioFile.exists()) return false
        outputFile.parentFile?.let { dir ->
            if (!dir.exists()) dir.mkdirs()
        }

        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        return try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val videoTrackIdx = findTrackIndex(videoExtractor, "video/") ?: return false
            val audioTrackIdx = findTrackIndex(audioExtractor, "audio/") ?: return false

            val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
            val audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)

            val videoMime = videoFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val audioMime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            if (!isMp4Compatible(videoMime, audioMime)) {
                Log.w(TAG, "Codecs no compatibles con MediaMuxer MP4: video=$videoMime audio=$audioMime")
                return false
            }

            videoExtractor.selectTrack(videoTrackIdx)
            audioExtractor.selectTrack(audioTrackIdx)

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideoTrack = muxer.addTrack(videoFormat)
            val outAudioTrack = muxer.addTrack(audioFormat)

            val maxInput = maxOf(
                DEFAULT_BUFFER_BYTES,
                getMaxInputSize(videoFormat),
                getMaxInputSize(audioFormat)
            )
            val buffer = ByteBuffer.allocate(maxInput)

            muxer.start()
            muxerStarted = true

            val videoSamples = copySamples(videoExtractor, muxer, outVideoTrack, buffer)
            val audioSamples = copySamples(audioExtractor, muxer, outAudioTrack, buffer)

            if (videoSamples <= 0 || audioSamples <= 0) {
                Log.w(TAG, "Pistas vacías tras muxing (video=$videoSamples audio=$audioSamples)")
                runCatching { outputFile.delete() }
                false
            } else {
                outputFile.exists() && outputFile.length() > 0L
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Fallo en MediaMuxer nativo; se usará respaldo", t)
            runCatching { outputFile.delete() }
            false
        } finally {
            runCatching {
                if (muxerStarted) muxer?.stop()
            }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun copySamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        outTrackIndex: Int,
        buffer: ByteBuffer
    ): Int {
        val info = MediaCodec.BufferInfo()
        var sampleCount = 0
        var lastPtsUs = -1L

        while (true) {
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break

            val sampleTime = extractor.sampleTime.coerceAtLeast(0L)
            val safePtsUs = if (sampleTime <= lastPtsUs && lastPtsUs >= 0L) {
                lastPtsUs + 1L
            } else {
                sampleTime
            }
            lastPtsUs = safePtsUs

            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = safePtsUs
            info.flags = extractor.sampleFlags

            muxer.writeSampleData(outTrackIndex, buffer, info)
            sampleCount++
            if (!extractor.advance()) break
        }
        return sampleCount
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (index in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix, ignoreCase = true)) {
                return index
            }
        }
        return null
    }

    private fun isMp4Compatible(videoMime: String, audioMime: String): Boolean {
        val videoOk = videoMime.equals("video/avc", ignoreCase = true) ||
            videoMime.equals("video/hevc", ignoreCase = true) ||
            videoMime.equals("video/mp4v-es", ignoreCase = true)
        val audioOk = audioMime.startsWith("audio/mp4a", ignoreCase = true) ||
            audioMime.equals("audio/mpeg", ignoreCase = true)
        return videoOk && audioOk
    }

    private fun getMaxInputSize(format: MediaFormat): Int {
        return if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(DEFAULT_BUFFER_BYTES)
        } else {
            DEFAULT_BUFFER_BYTES
        }
    }
}
