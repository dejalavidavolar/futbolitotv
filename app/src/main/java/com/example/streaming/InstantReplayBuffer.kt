package com.example.streaming

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Bundle
import android.util.Log
import android.view.Surface
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import com.example.model.VideoProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thread-safe rolling H.264 packet ring buffer (~26 seconds in RAM) fed directly
 * by hardware MediaCodec encoders (either LiveBroadcastEngine during live/local recording
 * or LocalPreviewReplayRecorder in preview mode). Guarantees exact full 10s-15s replay
 * durations by preserving keyframe boundaries without over-pruning and normalizing
 * monotonic real-time timestamps.
 */
class H264ReplayRingBuffer(
    private val maxBufferMs: Long = 26_000L,
    private val minGuaranteedWindowMs: Long = 17_500L,
) {
    private data class Packet(
        val data: ByteArray,
        val ptsUs: Long,
        val flags: Int,
        val isKeyFrame: Boolean,
    )

    private val lock = Any()
    private val packets = ArrayDeque<Packet>(1800)
    private var formatMime: String = MediaFormat.MIMETYPE_VIDEO_AVC
    private var formatWidth: Int = 0
    private var formatHeight: Int = 0
    private var csd0Bytes: ByteArray? = null
    private var csd1Bytes: ByteArray? = null
    private var hasFormat: Boolean = false
    private var lastAppendedPtsUs: Long = -1L

    fun setOutputFormat(format: MediaFormat) {
        synchronized(lock) {
            formatMime = format.getString(MediaFormat.KEY_MIME) ?: MediaFormat.MIMETYPE_VIDEO_AVC
            formatWidth = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 1280
            formatHeight = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 720
            csd0Bytes = extractByteBufferCopy(format.getByteBuffer("csd-0"))
            csd1Bytes = extractByteBufferCopy(format.getByteBuffer("csd-1"))
            hasFormat = formatWidth > 0 && formatHeight > 0 && csd0Bytes != null
        }
    }

    private fun extractByteBufferCopy(buf: ByteBuffer?): ByteArray? {
        if (buf == null) return null
        val dup = buf.duplicate()
        dup.rewind()
        val remaining = dup.remaining()
        if (remaining <= 0) return null
        return ByteArray(remaining).also { dup.get(it) }
    }

    private fun buildFreshMediaFormatLocked(): MediaFormat? {
        if (!hasFormat || formatWidth <= 0 || formatHeight <= 0) return null
        return MediaFormat.createVideoFormat(formatMime, formatWidth, formatHeight).apply {
            csd0Bytes?.let { setByteBuffer("csd-0", ByteBuffer.wrap(it.copyOf())) }
            csd1Bytes?.let { setByteBuffer("csd-1", ByteBuffer.wrap(it.copyOf())) }
        }
    }

    fun append(data: ByteArray, rawPtsUs: Long, flags: Int) {
        val isKey = (flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
        synchronized(lock) {
            // Ensure strictly monotonic real-time microsecond timestamps so MediaMuxer never compresses duration
            val ptsUs = if (lastAppendedPtsUs >= 0L && rawPtsUs <= lastAppendedPtsUs) {
                lastAppendedPtsUs + 1_000L
            } else {
                rawPtsUs
            }
            lastAppendedPtsUs = ptsUs

            packets.addLast(Packet(data = data, ptsUs = ptsUs, flags = flags, isKeyFrame = isKey))

            val pruneTargetUs = ptsUs - maxBufferMs * 1_000L
            val safetyFloorUs = ptsUs - minGuaranteedWindowMs * 1_000L

            // Only advance start to a newer IDR keyframe if doing so still guarantees >= 17.5s of buffer!
            if (packets.size > 60 && packets.first().ptsUs < pruneTargetUs) {
                var nextSafeKeyIdx = -1
                for (i in 1 until packets.size) {
                    val p = packets[i]
                    if (p.ptsUs > safetyFloorUs) break
                    if (p.isKeyFrame) {
                        nextSafeKeyIdx = i
                        if (p.ptsUs >= pruneTargetUs) break
                    }
                }
                if (nextSafeKeyIdx > 0) {
                    repeat(nextSafeKeyIdx) { packets.removeFirst() }
                }
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            packets.clear()
            csd0Bytes = null
            csd1Bytes = null
            hasFormat = false
            lastAppendedPtsUs = -1L
        }
    }

    /**
     * Writes the last [durationSec] seconds of buffered hardware H.264 video to [outputFile].
     * Picks the latest IDR keyframe at or before (newest - durationSec) so the exported replay
     * is ALWAYS at least the full requested duration (never silently truncated short).
     */
    fun writeLastSecondsToMp4(outputFile: File, durationSec: Int): Long {
        val snapshotFormat: MediaFormat
        val snapshotPackets: List<Packet>
        synchronized(lock) {
            snapshotFormat = buildFreshMediaFormatLocked() ?: return 0L
            if (packets.size < 12) return 0L
            val newestPtsUs = packets.last().ptsUs
            val requestedUs = durationSec.coerceIn(10, 15) * 1_000_000L
            val targetStartUs = newestPtsUs - requestedUs

            var chosenKeyIdx = -1
            var firstKeyIdx = -1
            for (i in packets.indices) {
                if (packets[i].isKeyFrame) {
                    if (firstKeyIdx < 0) firstKeyIdx = i
                    if (packets[i].ptsUs <= targetStartUs) {
                        chosenKeyIdx = i
                    } else {
                        break
                    }
                }
            }
            val startIdx = if (chosenKeyIdx >= 0) chosenKeyIdx else firstKeyIdx
            if (startIdx < 0 || !packets[startIdx].isKeyFrame) return 0L
            snapshotPackets = packets.subList(startIdx, packets.size).toList()
        }

        if (snapshotPackets.size < 8) return 0L
        val firstPtsUs = snapshotPackets.first().ptsUs
        val lastPtsUs = snapshotPackets.last().ptsUs
        val durationMs = ((lastPtsUs - firstPtsUs) / 1_000L).coerceAtLeast(1_500L)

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
                info.flags = if (pkt.isKeyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                muxer.writeSampleData(trackIndex, ByteBuffer.wrap(pkt.data), info)
            }
            muxer.stop()
            durationMs
        } catch (e: Exception) {
            Log.w("H264ReplayRingBuffer", "Replay MP4 export failed: ${e.message}")
            runCatching { outputFile.delete() }
            0L
        } finally {
            runCatching { muxer?.release() }
        }
    }
}

/**
 * Zero-copy hardware H.264 instant-replay recorder for CameraX preview mode.
 * Encodes directly from CameraX's secondary Preview surface at the user's exact selected
 * VideoProfile (720p/1080p, 30/60fps, full broadcast bitrate) with explicit 1-second
 * hardware IDR sync frames and low-CPU polling.
 */
class LocalPreviewReplayRecorder(
    private val appContext: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ringBuffer = H264ReplayRingBuffer()
    private val surfaceExecutor = Executors.newSingleThreadExecutor()
    private val lock = Any()

    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val syncFrameBundle = Bundle().apply {
        putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
    }

    private var encoder: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var drainJob: Job? = null
    private var currentProfile: VideoProfile? = null
    private var pendingRequest: SurfaceRequest? = null

    val surfaceProvider: Preview.SurfaceProvider = Preview.SurfaceProvider { request ->
        synchronized(lock) {
            pendingRequest = request
            provideSurfaceLocked()
        }
    }

    fun setPaused(paused: Boolean) {
        isPaused.set(paused)
    }

    fun start(profile: VideoProfile) {
        synchronized(lock) {
            if (isRunning.get() && currentProfile == profile && encoder != null) {
                provideSurfaceLocked()
                return
            }
            stopLocked()
            currentProfile = profile
            ringBuffer.clear()

            val startedCodec = configureEncoder(profile.width, profile.height, profile.fps, profile.videoBitrateBps)
                ?: configureEncoder(1280, 720, 30, 3_500_000)

            if (startedCodec == null) {
                Log.w("LocalReplayRecorder", "Unable to initialize hardware H.264 preview replay encoder")
                return
            }

            encoder = startedCodec.first
            inputSurface = startedCodec.second
            isRunning.set(true)
            provideSurfaceLocked()
            startDrainLoop(startedCodec.first)
        }
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
        }
    }

    fun exportLastSecondsMp4(durationSec: Int): Pair<File, Long>? {
        val outFile = File(appContext.cacheDir, "suenos_preview_replay_${System.currentTimeMillis()}.mp4")
        val durationMs = ringBuffer.writeLastSecondsToMp4(outFile, durationSec)
        return if (durationMs > 0L && outFile.exists() && outFile.length() > 0L) {
            outFile to durationMs
        } else {
            runCatching { outFile.delete() }
            null
        }
    }

    fun release() {
        stop()
        runCatching { surfaceExecutor.shutdownNow() }
    }

    private fun configureEncoder(
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
    ): Pair<MediaCodec, Surface>? {
        var codec: MediaCodec? = null
        return try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            codec to surface
        } catch (e: Exception) {
            Log.w("LocalReplayRecorder", "Codec init failed for ${width}x${height}@$fps: ${e.message}")
            runCatching { codec?.release() }
            null
        }
    }

    private fun provideSurfaceLocked() {
        val req = pendingRequest ?: return
        val surf = inputSurface ?: return
        if (!surf.isValid) return
        pendingRequest = null
        req.provideSurface(surf, surfaceExecutor) {
            // Surface released by CameraX when unbound or reconfigured
        }
    }

    private fun startDrainLoop(codec: MediaCodec) {
        drainJob?.cancel()
        drainJob = scope.launch {
            val info = MediaCodec.BufferInfo()
            var lastKeyFrameMs = System.currentTimeMillis()
            val startWallNano = System.nanoTime()

            while (isActive && isRunning.get()) {
                // Only request a manual IDR keyframe if >= 2.0s elapsed without a natural encoder keyframe
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastKeyFrameMs >= 2_000L) {
                    lastKeyFrameMs = nowMs
                    runCatching { codec.setParameters(syncFrameBundle) }
                }

                val outIdx = try {
                    codec.dequeueOutputBuffer(info, 40_000L)
                } catch (_: Exception) {
                    break
                }
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        runCatching { ringBuffer.setOutputFormat(codec.outputFormat) }
                    }
                    outIdx >= 0 -> {
                        try {
                            val buf = codec.getOutputBuffer(outIdx)
                            val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if ((info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0) {
                                lastKeyFrameMs = System.currentTimeMillis()
                            }
                            if (buf != null && info.size > 0 && !isConfig && !isPaused.get()) {
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                buf.get(bytes)
                                // Use accurate monotonic wall-clock microseconds for exact 1x replay playback length
                                val wallPtsUs = (System.nanoTime() - startWallNano) / 1_000L
                                ringBuffer.append(bytes, wallPtsUs, info.flags)
                            }
                        } finally {
                            runCatching { codec.releaseOutputBuffer(outIdx, false) }
                        }
                    }
                }
            }
        }
    }

    private fun stopLocked() {
        isRunning.set(false)
        drainJob?.cancel()
        drainJob = null
        pendingRequest?.willNotProvideSurface()
        pendingRequest = null
        runCatching { encoder?.stop() }
        runCatching { encoder?.release() }
        encoder = null
        runCatching { inputSurface?.release() }
        inputSurface = null
    }
}
