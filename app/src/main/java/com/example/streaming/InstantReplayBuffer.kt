package com.example.streaming

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.camera.core.ImageProxy
import com.example.model.ReplayCapturedFrame
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Thread-safe rolling H.264 packet ring buffer (~18 seconds in RAM) fed directly
 * by LiveBroadcastEngine's hardware MediaCodec encoder. Exports the last 10-15s
 * starting cleanly on an IDR keyframe to an MP4 file in <40ms via MediaMuxer.
 */
class H264ReplayRingBuffer(
    private val maxBufferMs: Long = 18_500L,
) {
    private data class Packet(
        val data: ByteArray,
        val ptsUs: Long,
        val flags: Int,
        val isKeyFrame: Boolean,
    )

    private val lock = Any()
    private val packets = ArrayDeque<Packet>(600)
    private var outputFormat: MediaFormat? = null

    fun setOutputFormat(format: MediaFormat) {
        synchronized(lock) {
            outputFormat = format
        }
    }

    fun append(data: ByteArray, ptsUs: Long, flags: Int) {
        val isKey = (flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
        synchronized(lock) {
            packets.addLast(Packet(data = data, ptsUs = ptsUs, flags = flags, isKeyFrame = isKey))
            val cutoffUs = ptsUs - maxBufferMs * 1_000L
            // Drop old packets only up to a keyframe boundary so the buffer always begins cleanly
            while (packets.size > 30 && packets.first().ptsUs < cutoffUs) {
                packets.removeFirst()
            }
            while (packets.isNotEmpty() && !packets.first().isKeyFrame) {
                packets.removeFirst()
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            packets.clear()
            outputFormat = null
        }
    }

    /**
     * Writes the last [durationSec] seconds of buffered live video to [outputFile].
     * Returns actual clip duration in ms, or 0L if insufficient frames are buffered yet.
     */
    fun writeLastSecondsToMp4(outputFile: File, durationSec: Int): Long {
        val snapshotFormat: MediaFormat
        val snapshotPackets: List<Packet>
        synchronized(lock) {
            snapshotFormat = outputFormat ?: return 0L
            if (packets.size < 15) return 0L
            val newestPtsUs = packets.last().ptsUs
            val targetStartUs = newestPtsUs - durationSec.coerceIn(10, 15) * 1_000_000L

            // Find the latest IDR keyframe at or before targetStartUs (or first available keyframe)
            var startIdx = 0
            for (i in packets.indices) {
                if (packets[i].isKeyFrame) {
                    if (packets[i].ptsUs <= targetStartUs) {
                        startIdx = i
                    } else {
                        if (startIdx == 0 && !packets[0].isKeyFrame) {
                            startIdx = i
                        }
                        break
                    }
                }
            }
            if (!packets[startIdx].isKeyFrame) return 0L
            snapshotPackets = packets.subList(startIdx, packets.size).toList()
        }

        if (snapshotPackets.size < 10) return 0L
        val firstPtsUs = snapshotPackets.first().ptsUs
        val lastPtsUs = snapshotPackets.last().ptsUs
        val durationMs = ((lastPtsUs - firstPtsUs) / 1_000L).coerceAtLeast(1_000L)

        var muxer: MediaMuxer? = null
        return try {
            if (outputFile.exists()) outputFile.delete()
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackIndex = muxer.addTrack(snapshotFormat)
            muxer.start()

            val info = MediaCodec.BufferInfo()
            var lastWrittenPtsUs = -1L
            for (pkt in snapshotPackets) {
                var normPts = (pkt.ptsUs - firstPtsUs).coerceAtLeast(0L)
                if (normPts <= lastWrittenPtsUs) {
                    normPts = lastWrittenPtsUs + 1_000L
                }
                lastWrittenPtsUs = normPts
                info.offset = 0
                info.size = pkt.data.size
                info.presentationTimeUs = normPts
                info.flags = pkt.flags
                muxer.writeSampleData(trackIndex, ByteBuffer.wrap(pkt.data), info)
            }
            muxer.stop()
            durationMs
        } catch (_: Exception) {
            runCatching { outputFile.delete() }
            0L
        } finally {
            runCatching { muxer?.release() }
        }
    }
}

/**
 * Lightweight rolling camera frame buffer (~12fps compressed JPEG frames, ~16s window)
 * used ONLY while in CameraX preview mode (before going live) so instant goal replays
 * work seamlessly even during offline testing without adding a 3rd hardware surface.
 */
class PreviewFrameRingBuffer(
    private val maxBufferMs: Long = 16_000L,
    private val minFrameIntervalMs: Long = 80L, // ~12.5fps
    private val maxFrameWidthPx: Int = 640,
) {
    private val lock = Any()
    private val frames = ArrayDeque<ReplayCapturedFrame>(220)
    private var lastCaptureMs = 0L

    fun offerImageProxy(imageProxy: ImageProxy) {
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastCaptureMs < minFrameIntervalMs) return
        lastCaptureMs = nowMs

        runCatching {
            val rawBitmap = imageProxy.toBitmap()
            val rotation = imageProxy.imageInfo.rotationDegrees
            val upright = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, false).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            val scaled = if (upright.width > maxFrameWidthPx) {
                val ratio = maxFrameWidthPx.toFloat() / upright.width.toFloat()
                val targetH = (upright.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(upright, maxFrameWidthPx, targetH, true).also {
                    if (it !== upright) upright.recycle()
                }
            } else {
                upright
            }

            val baos = ByteArrayOutputStream(24 * 1024)
            scaled.compress(Bitmap.CompressFormat.JPEG, 72, baos)
            scaled.recycle()

            val entry = ReplayCapturedFrame(timestampMs = nowMs, jpegBytes = baos.toByteArray())
            synchronized(lock) {
                frames.addLast(entry)
                val cutoff = nowMs - maxBufferMs
                while (frames.isNotEmpty() && frames.first().timestampMs < cutoff) {
                    frames.removeFirst()
                }
            }
        }
    }

    fun snapshotLastSeconds(durationSec: Int): List<ReplayCapturedFrame> {
        synchronized(lock) {
            if (frames.size < 6) return emptyList()
            val newestMs = frames.last().timestampMs
            val cutoffMs = newestMs - durationSec.coerceIn(10, 15) * 1_000L
            return frames.filter { it.timestampMs >= cutoffMs }
        }
    }

    fun clear() {
        synchronized(lock) {
            frames.clear()
        }
    }
}
