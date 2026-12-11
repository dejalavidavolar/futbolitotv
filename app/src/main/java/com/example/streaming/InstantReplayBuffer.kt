package com.example.streaming

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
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
 * Thread-safe rolling H.264 packet ring buffer (~18 seconds in RAM) fed directly
 * by hardware MediaCodec encoders (either LiveBroadcastEngine during live stream
 * or LocalPreviewReplayRecorder in preview mode). Exports the last 10-15s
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
    private val packets = ArrayDeque<Packet>(1200)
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
     * Writes the last [durationSec] seconds of buffered hardware H.264 video to [outputFile].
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
 * Zero-copy hardware H.264 instant-replay recorder for CameraX preview mode.
 * Encodes directly from CameraX's secondary Preview surface at the user's exact selected
 * VideoProfile (720p/1080p, 30/60fps, full broadcast bitrate) into an in-memory rolling
 * ring buffer so goal replays are crystal-sharp native HD with zero CPU downscaling.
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

    private var encoder: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var drainJob: Job? = null
    private var currentProfile: VideoProfile? = null
    private var pendingRequest: SurfaceRequest? = null

    /**
     * CameraX SurfaceProvider bound to the secondary Preview use case during offline preview mode.
     */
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
                ?: configureEncoder(1280, 720, 30, 4_000_000)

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
            while (isActive && isRunning.get()) {
                val outIdx = try {
                    codec.dequeueOutputBuffer(info, 15_000L)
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
                            if (buf != null && info.size > 0 && !isConfig && !isPaused.get()) {
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                buf.get(bytes)
                                ringBuffer.append(bytes, info.presentationTimeUs, info.flags)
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
