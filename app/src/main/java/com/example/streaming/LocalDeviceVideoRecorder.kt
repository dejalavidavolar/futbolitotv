package com.example.streaming

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zero-permission Scoped Storage MP4 recorder (Android 10+ MediaStore Movies/Sueños TV,
 * with app-external Movies fallback on API 24-28). Tees hardware-encoded H.264 video
 * and AAC audio straight to disk with negligible CPU overhead.
 */
class LocalDeviceVideoRecorder(
    private val appContext: Context,
) {
    private val lock = Any()
    private var muxer: MediaMuxer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var mediaStoreUri: Uri? = null
    private var legacyFile: File? = null
    private var displayFileName: String = ""

    private var videoFormat: MediaFormat? = null
    private var audioFormat: MediaFormat? = null
    private var videoTrackIndex: Int = -1
    private var audioTrackIndex: Int = -1
    private var muxerStarted: Boolean = false
    private var hasReceivedVideoKeyFrame: Boolean = false
    private var videoBasePtsUs: Long = -1L
    private var audioBasePtsUs: Long = -1L
    private var lastVideoPtsUs: Long = -1L
    private var lastAudioPtsUs: Long = -1L
    private var samplesWritten: Long = 0L
    private var active: Boolean = false
    private val videoBufferInfo = MediaCodec.BufferInfo()
    private val audioBufferInfo = MediaCodec.BufferInfo()

    fun start(streamTitle: String = ""): Boolean {
        synchronized(lock) {
            if (active) return true
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val cleanBase = streamTitle
                .trim()
                .replace(Regex("[\\\\/:*?\"<>|]+"), "")
                .replace(Regex("\\s+"), " ")
                .take(48)
            displayFileName = if (cleanBase.isNotBlank()) {
                "$cleanBase - $stamp.mp4"
            } else {
                "SuenosTV_$stamp.mp4"
            }

            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, displayFileName)
                        if (cleanBase.isNotBlank()) {
                            put(MediaStore.Video.Media.TITLE, cleanBase)
                        }
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Sueños TV")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val uri = appContext.contentResolver.insert(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        values,
                    ) ?: return false
                    val descriptor = appContext.contentResolver.openFileDescriptor(uri, "rw")
                        ?: run {
                            appContext.contentResolver.delete(uri, null, null)
                            return false
                        }
                    mediaStoreUri = uri
                    pfd = descriptor
                    muxer = MediaMuxer(descriptor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                } else {
                    val moviesDir = File(
                        appContext.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: appContext.filesDir,
                        "Sueños TV",
                    ).apply { mkdirs() }
                    val outFile = File(moviesDir, displayFileName)
                    legacyFile = outFile
                    muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                }

                videoFormat = null
                audioFormat = null
                videoTrackIndex = -1
                audioTrackIndex = -1
                muxerStarted = false
                hasReceivedVideoKeyFrame = false
                videoBasePtsUs = -1L
                audioBasePtsUs = -1L
                lastVideoPtsUs = -1L
                lastAudioPtsUs = -1L
                samplesWritten = 0L
                active = true
                true
            } catch (e: Exception) {
                Log.w("LocalDeviceRecorder", "Failed to start device recorder: ${e.message}")
                cleanupFailedLocked()
                false
            }
        }
    }

    fun setVideoFormat(format: MediaFormat) {
        synchronized(lock) {
            if (!active || muxerStarted) return
            videoFormat = format
            maybeStartMuxerLocked()
        }
    }

    fun setAudioFormat(format: MediaFormat) {
        synchronized(lock) {
            if (!active || muxerStarted) return
            audioFormat = format
            maybeStartMuxerLocked()
        }
    }

    private fun maybeStartMuxerLocked() {
        val m = muxer ?: return
        val vFmt = videoFormat ?: return
        val aFmt = audioFormat ?: return
        try {
            videoTrackIndex = m.addTrack(vFmt)
            audioTrackIndex = m.addTrack(aFmt)
            m.start()
            muxerStarted = true
        } catch (e: Exception) {
            Log.w("LocalDeviceRecorder", "Muxer start failed: ${e.message}")
            cleanupFailedLocked()
        }
    }

    fun writeVideoSample(data: ByteArray, ptsUs: Long, flags: Int) {
        synchronized(lock) {
            if (!active) return
            // If audio track wasn't ready after video starts streaming, start video-only if needed later;
            // normally both video & audio formats arrive within 80ms of pipeline start.
            if (!muxerStarted) {
                val m = muxer
                val vFmt = videoFormat
                if (m != null && vFmt != null && audioFormat == null && videoBasePtsUs >= 0L && (ptsUs - videoBasePtsUs) > 1_200_000L) {
                    runCatching {
                        videoTrackIndex = m.addTrack(vFmt)
                        m.start()
                        muxerStarted = true
                    }
                } else {
                    if (videoBasePtsUs < 0L) videoBasePtsUs = ptsUs
                    return
                }
            }
            if (videoTrackIndex < 0) return

            val isKey = (flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
            if (!hasReceivedVideoKeyFrame) {
                if (!isKey) return
                hasReceivedVideoKeyFrame = true
                videoBasePtsUs = ptsUs
            }

            var normPts = (ptsUs - videoBasePtsUs).coerceAtLeast(0L)
            if (normPts <= lastVideoPtsUs) normPts = lastVideoPtsUs + 1_000L
            lastVideoPtsUs = normPts

            videoBufferInfo.set(0, data.size, normPts, flags)
            runCatching {
                muxer?.writeSampleData(videoTrackIndex, ByteBuffer.wrap(data), videoBufferInfo)
                samplesWritten++
            }
        }
    }

    fun writeAudioSample(data: ByteArray, ptsUs: Long, flags: Int) {
        synchronized(lock) {
            if (!active || !muxerStarted || audioTrackIndex < 0 || !hasReceivedVideoKeyFrame) return
            if (audioBasePtsUs < 0L) {
                audioBasePtsUs = if (videoBasePtsUs >= 0L && ptsUs >= videoBasePtsUs) videoBasePtsUs else ptsUs
            }
            var normPts = (ptsUs - audioBasePtsUs).coerceAtLeast(0L)
            if (normPts <= lastAudioPtsUs) normPts = lastAudioPtsUs + 1_000L
            lastAudioPtsUs = normPts

            audioBufferInfo.set(0, data.size, normPts, flags)
            runCatching {
                muxer?.writeSampleData(audioTrackIndex, ByteBuffer.wrap(data), audioBufferInfo)
            }
        }
    }

    /**
     * Finalizes the MP4 file into Movies/Sueños TV and returns the saved display name if non-empty.
     */
    fun stopAndFinalize(): String? {
        synchronized(lock) {
            if (!active) return null
            active = false
            val savedSamples = samplesWritten
            val name = displayFileName

            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            muxer = null
            runCatching { pfd?.close() }
            pfd = null

            val uri = mediaStoreUri
            mediaStoreUri = null
            val legacy = legacyFile
            legacyFile = null

            return if (savedSamples >= 10L) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri != null) {
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    runCatching { appContext.contentResolver.update(uri, doneValues, null, null) }
                }
                name
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri != null) {
                    runCatching { appContext.contentResolver.delete(uri, null, null) }
                }
                legacy?.let { runCatching { it.delete() } }
                null
            }
        }
    }

    private fun cleanupFailedLocked() {
        active = false
        muxerStarted = false
        runCatching { muxer?.release() }
        muxer = null
        runCatching { pfd?.close() }
        pfd = null
        mediaStoreUri?.let { uri ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { appContext.contentResolver.delete(uri, null, null) }
            }
        }
        mediaStoreUri = null
        legacyFile?.let { runCatching { it.delete() } }
        legacyFile = null
    }
}
