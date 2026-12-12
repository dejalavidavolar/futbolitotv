package com.example.streaming

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ReplayTransitionEvent
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
import com.example.model.VideoProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Hardware-accelerated broadcast & local MP4 recording engine for YouTube RTMP/RTMPS.
 * Supports:
 * - Live YouTube RTMP streaming with decoupled non-blocking network queue & seamless 6-attempt auto-reconnect
 * - Simultaneous zero-overhead local MP4 backup to Movies/Sueños TV that never drops during brief network hiccups
 * - Exact 10-15s H.264 instant goal replay buffer with natural keyframe tracking
 */
class LiveBroadcastEngine(
    private val appContext: Context,
) {
    private sealed interface RtmpPacket {
        class Video(val data: ByteArray, val timestampMs: Int, val isKeyFrame: Boolean) : RtmpPacket
        class Audio(val data: ByteArray, val timestampMs: Int) : RtmpPacket
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rtmpPublisher = RtmpPublisher()
    private val h264ReplayBuffer = H264ReplayRingBuffer()
    private val deviceRecorder = LocalDeviceVideoRecorder(appContext)
    private val rtmpQueue = LinkedBlockingQueue<RtmpPacket>(120)
    private val syncFrameBundle = Bundle().apply {
        putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
    }

    private val _connectionState = MutableStateFlow<StreamConnectionState>(StreamConnectionState.Idle)
    val connectionState: StateFlow<StreamConnectionState> = _connectionState.asStateFlow()

    private val _lastSavedFileName = MutableStateFlow<String?>(null)
    val lastSavedFileName: StateFlow<String?> = _lastSavedFileName.asStateFlow()

    private val isPipelineActive = AtomicBoolean(false)
    private val isDeviceRecordingEnabled = AtomicBoolean(false)
    private val isMicMuted = AtomicBoolean(false)
    private val isReplayInjecting = AtomicBoolean(false)
    private val isReconnecting = AtomicBoolean(false)
    private val awaitingKeyframeAfterReconnect = AtomicBoolean(false)
    private val overlayVersion = AtomicLong(0L)

    @Volatile private var activeSettings: StreamSettings? = null
    @Volatile private var activeProfile: VideoProfile? = null
    @Volatile private var activeStreamTitle: String = ""
    @Volatile private var cachedSps: ByteArray? = null
    @Volatile private var cachedPps: ByteArray? = null
    @Volatile private var cachedAsc: ByteArray? = null

    @Volatile private var currentMatch = MatchState()
    @Volatile private var currentOverlay = OverlayConfig()
    @Volatile private var currentReplayTransition: ReplayTransitionEvent? = null
    @Volatile private var currentDisplayRotation: Int = Surface.ROTATION_90

    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var compositor: EglOverlayCompositor? = null
    private var overlayRenderer: OverlayBitmapRenderer? = null
    private var streamReplayPlayer: MediaPlayer? = null
    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null
    private val surfaceLock = Any()
    private var pendingSurfaceRequest: SurfaceRequest? = null
    private val surfaceExecutor = Executors.newSingleThreadExecutor()

    private var streamJobs = mutableListOf<Job>()
    private var streamStartMs = 0L

    val encoderSurfaceProvider: Preview.SurfaceProvider = Preview.SurfaceProvider { request ->
        synchronized(surfaceLock) {
            pendingSurfaceRequest = request
            provideCameraSurfaceIfReadyLocked()
        }
    }

    fun isCurrentlyRunning(): Boolean = isPipelineActive.get()

    fun clearSavedNotice() {
        _lastSavedFileName.value = null
    }

    fun setMicMuted(muted: Boolean) {
        isMicMuted.set(muted)
    }

    fun setDisplayRotation(surfaceRotation: Int) {
        if (surfaceRotation == Surface.ROTATION_90 || surfaceRotation == Surface.ROTATION_270) {
            currentDisplayRotation = surfaceRotation
            compositor?.setDisplayRotation(surfaceRotation)
        }
    }

    fun updateOverlayState(
        match: MatchState,
        overlay: OverlayConfig,
        replayTransition: ReplayTransitionEvent? = currentReplayTransition,
    ) {
        currentMatch = match
        currentOverlay = overlay
        currentReplayTransition = replayTransition
        val renderer = overlayRenderer
        if (renderer != null && isPipelineActive.get()) {
            glHandler?.post {
                renderer.render(
                    match = match,
                    overlay = overlay,
                    replayTransition = replayTransition,
                    nowElapsedMs = SystemClock.elapsedRealtime(),
                )
                overlayVersion.incrementAndGet()
            }
        }
    }

    /**
     * Exports the last [durationSec] seconds of active hardware H.264 video to a local cache MP4 file.
     */
    fun exportLiveReplayMp4(durationSec: Int): Pair<File, Long>? {
        if (!isPipelineActive.get()) return null
        val outFile = File(appContext.cacheDir, "suenos_goal_replay_${System.currentTimeMillis()}.mp4")
        val durationMs = h264ReplayBuffer.writeLastSecondsToMp4(outFile, durationSec)
        return if (durationMs > 0L && outFile.exists() && outFile.length() > 0L) {
            outFile to durationMs
        } else {
            Log.w("LiveBroadcastEngine", "Live replay export returned 0ms or empty file")
            runCatching { outFile.delete() }
            null
        }
    }

    /**
     * Injects [mp4File] directly into the live RTMP stream / local MP4 recording via the OpenGL ES
     * replay surface and automatically switches back to real-time camera upon completion.
     */
    fun startLiveStreamReplay(mp4File: File, onCompleted: () -> Unit) {
        val replaySurface = compositor?.replayInputSurface
        if (!isPipelineActive.get() || replaySurface == null || !mp4File.exists() || mp4File.length() <= 0L) {
            Log.w("LiveBroadcastEngine", "Cannot start live stream replay (pipelineActive=${isPipelineActive.get()}, fileExists=${mp4File.exists()})")
            return
        }
        stopLiveStreamReplay()
        val completedOnce = AtomicBoolean(false)
        fun finishOnce() {
            if (completedOnce.compareAndSet(false, true)) {
                stopLiveStreamReplay()
                onCompleted()
            }
        }

        runCatching {
            val player = MediaPlayer().apply {
                setDataSource(mp4File.absolutePath)
                setVolume(0f, 0f)
                setSurface(replaySurface)
                setOnPreparedListener { mp ->
                    if (isPipelineActive.get() && streamReplayPlayer === mp) {
                        isReplayInjecting.set(true)
                        runCatching { mp.start() }.onFailure { err ->
                            Log.w("LiveBroadcastEngine", "Replay start failed: ${err.message}")
                            finishOnce()
                        }
                    } else {
                        runCatching { mp.release() }
                    }
                }
                setOnCompletionListener {
                    finishOnce()
                }
                setOnErrorListener { _, what, extra ->
                    Log.w("LiveBroadcastEngine", "Replay MediaPlayer error what=$what extra=$extra")
                    finishOnce()
                    true
                }
                prepareAsync()
            }
            streamReplayPlayer = player
        }.onFailure { err ->
            Log.w("LiveBroadcastEngine", "Failed to initialize live replay MediaPlayer: ${err.message}")
            finishOnce()
        }
    }

    fun stopLiveStreamReplay() {
        isReplayInjecting.set(false)
        streamReplayPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        streamReplayPlayer = null
    }

    /**
     * Starts live YouTube RTMP streaming (and simultaneously saves to device if enabled in settings).
     */
    fun startBroadcast(settings: StreamSettings, match: MatchState, overlay: OverlayConfig) {
        if (isPipelineActive.get()) return
        currentMatch = match
        currentOverlay = overlay
        h264ReplayBuffer.clear()
        _lastSavedFileName.value = null

        if (!settings.hasManualKey) {
            _connectionState.value = StreamConnectionState.Error("Ingresa tu servidor y clave RTMP en Ajustes → YouTube para transmitir.")
            return
        }

        _connectionState.value = StreamConnectionState.Connecting
        val profile = settings.videoProfile
        val streamTitle = match.broadcastTitle()
        activeSettings = settings
        activeProfile = profile
        activeStreamTitle = streamTitle
        cachedSps = null
        cachedPps = null
        cachedAsc = null
        rtmpQueue.clear()
        isReconnecting.set(false)
        awaitingKeyframeAfterReconnect.set(false)

        val job = scope.launch {
            try {
                rtmpPublisher.connect(
                    fullUrl = settings.fullEndpoint(),
                    width = profile.width,
                    height = profile.height,
                    fps = profile.fps,
                    videoBitrateBps = profile.videoBitrateBps,
                    audioBitrateBps = profile.audioBitrateBps,
                    streamTitle = streamTitle,
                )

                val recordLocal = settings.saveRecordingToDevice && deviceRecorder.start(streamTitle)
                isDeviceRecordingEnabled.set(recordLocal)

                setupHardwarePipeline(profile)
                isPipelineActive.set(true)
                streamStartMs = System.currentTimeMillis()
                _connectionState.value = StreamConnectionState.Live(
                    startedAtMs = streamStartMs,
                    isSavingToDevice = recordLocal,
                )

                launchRtmpSenderLoop()
                launchVideoDrainLoop()
                launchAudioPipeline(profile)
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() }
                    ?: "No se pudo conectar por RTMP. Verifica tu conexión y clave de transmisión."
                stopInternal(StreamConnectionState.Error(msg))
            }
        }
        streamJobs.add(job)
    }

    fun stopBroadcast() {
        scope.launch {
            stopInternal(StreamConnectionState.Idle)
        }
    }

    fun clearError() {
        if (_connectionState.value is StreamConnectionState.Error) {
            _connectionState.value = StreamConnectionState.Idle
        }
    }

    private fun setupHardwarePipeline(profile: VideoProfile) {
        val baseVideoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, profile.width, profile.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, profile.videoBitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, profile.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        // Prefer AVC High Profile for sharper HD broadcast text & graphics, with automatic fallback
        val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val highProfileConfigured = runCatching {
            val highFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, profile.width, profile.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, profile.videoBitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, profile.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel41)
            }
            vCodec.configure(highFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            true
        }.getOrDefault(false)
        if (!highProfileConfigured) {
            runCatching { vCodec.reset() }
            vCodec.configure(baseVideoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        val inputSurface: Surface = vCodec.createInputSurface()
        vCodec.start()
        videoEncoder = vCodec

        val renderer = OverlayBitmapRenderer(appContext, profile.width, profile.height).apply {
            render(
                match = currentMatch,
                overlay = currentOverlay,
                replayTransition = currentReplayTransition,
                nowElapsedMs = SystemClock.elapsedRealtime(),
            )
        }
        overlayRenderer = renderer
        overlayVersion.incrementAndGet()

        val thread = HandlerThread("SuenosTvGlThread").apply { start() }
        glThread = thread
        val handler = Handler(thread.looper)
        glHandler = handler

        val initDone = AtomicBoolean(false)
        var initError: Throwable? = null
        val frameIntervalNs = 1_000_000_000L / profile.fps.coerceAtLeast(15)
        var lastFrameNs = 0L

        handler.post {
            try {
                val comp = EglOverlayCompositor(inputSurface, profile.width, profile.height)
                comp.init()
                comp.setDisplayRotation(currentDisplayRotation)
                compositor = comp

                comp.cameraSurfaceTexture?.setOnFrameAvailableListener({
                    if (!isPipelineActive.get()) return@setOnFrameAvailableListener
                    if (isReplayInjecting.get()) {
                        runCatching { comp.cameraSurfaceTexture?.updateTexImage() }
                        return@setOnFrameAvailableListener
                    }
                    val nowNs = System.nanoTime()
                    if (nowNs - lastFrameNs < frameIntervalNs * 8 / 10) {
                        runCatching { comp.cameraSurfaceTexture?.updateTexImage() }
                        return@setOnFrameAvailableListener
                    }
                    lastFrameNs = nowNs
                    runCatching {
                        val matchSnap = currentMatch
                        val transitionSnap = currentReplayTransition
                        if (renderer.hasActiveAnimation(matchSnap, transitionSnap)) {
                            renderer.render(
                                match = matchSnap,
                                overlay = currentOverlay,
                                replayTransition = transitionSnap,
                                nowElapsedMs = SystemClock.elapsedRealtime(),
                            )
                            overlayVersion.incrementAndGet()
                        }
                        comp.drawFrame(renderer.bitmap, overlayVersion.get(), nowNs)
                    }
                }, handler)

                comp.replaySurfaceTexture?.setOnFrameAvailableListener({
                    if (!isPipelineActive.get() || !isReplayInjecting.get()) {
                        runCatching { comp.replaySurfaceTexture?.updateTexImage() }
                        return@setOnFrameAvailableListener
                    }
                    val nowNs = System.nanoTime()
                    lastFrameNs = nowNs
                    runCatching {
                        val matchSnap = currentMatch
                        val transitionSnap = currentReplayTransition
                        if (renderer.hasActiveAnimation(matchSnap, transitionSnap)) {
                            renderer.render(
                                match = matchSnap,
                                overlay = currentOverlay,
                                replayTransition = transitionSnap,
                                nowElapsedMs = SystemClock.elapsedRealtime(),
                            )
                            overlayVersion.incrementAndGet()
                        }
                        comp.drawReplayFrame(renderer.bitmap, overlayVersion.get(), nowNs)
                    }
                }, handler)

                provideCameraSurfaceIfReady()
            } catch (t: Throwable) {
                initError = t
            } finally {
                initDone.set(true)
            }
        }

        val deadline = System.currentTimeMillis() + 3000L
        while (!initDone.get() && System.currentTimeMillis() < deadline) {
            Thread.sleep(15)
        }
        initError?.let { throw it }
    }

    private fun provideCameraSurfaceIfReady() {
        synchronized(surfaceLock) {
            provideCameraSurfaceIfReadyLocked()
        }
    }

    private fun provideCameraSurfaceIfReadyLocked() {
        val request = pendingSurfaceRequest ?: return
        val comp = compositor ?: return
        val surface = comp.cameraInputSurface ?: return
        if (!surface.isValid) return
        pendingSurfaceRequest = null

        val srcW = request.resolution.width
        val srcH = request.resolution.height
        comp.updateCameraBufferSize(srcW, srcH)
        comp.setCameraInputConfig(srcW, srcH, 0)
        request.setTransformationInfoListener(surfaceExecutor) { info ->
            comp.setCameraInputConfig(srcW, srcH, info.rotationDegrees)
        }
        request.provideSurface(surface, surfaceExecutor) {
            // Surface released by CameraX
        }
    }

    private fun enqueueRtmpPacket(packet: RtmpPacket) {
        if (!isPipelineActive.get() || isReconnecting.get()) return
        if (packet is RtmpPacket.Video) {
            if (awaitingKeyframeAfterReconnect.get()) {
                if (!packet.isKeyFrame) return
                awaitingKeyframeAfterReconnect.set(false)
            }
            // Under cellular upload congestion, shed queued video frames cleanly and request a fresh IDR keyframe
            if (rtmpQueue.size >= 75) {
                var droppedVideo = false
                val iter = rtmpQueue.iterator()
                while (iter.hasNext()) {
                    val queued = iter.next()
                    if (queued is RtmpPacket.Video) {
                        iter.remove()
                        droppedVideo = true
                    }
                }
                if (droppedVideo && !packet.isKeyFrame) {
                    awaitingKeyframeAfterReconnect.set(true)
                    runCatching { videoEncoder?.setParameters(syncFrameBundle) }
                    return
                }
            }
        }
        if (!rtmpQueue.offer(packet)) {
            rtmpQueue.poll()
            rtmpQueue.offer(packet)
        }
    }

    private fun launchRtmpSenderLoop() {
        val job = scope.launch {
            while (isActive && isPipelineActive.get()) {
                val packet = try {
                    rtmpQueue.poll(120L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    break
                } ?: continue

                if (isReconnecting.get()) continue

                try {
                    when (packet) {
                        is RtmpPacket.Video -> rtmpPublisher.sendVideoFrame(packet.data, packet.timestampMs, packet.isKeyFrame)
                        is RtmpPacket.Audio -> rtmpPublisher.sendAudioFrame(packet.data, packet.timestampMs)
                    }
                    if (rtmpQueue.isEmpty()) {
                        rtmpPublisher.flush()
                    }
                } catch (_: Exception) {
                    if (!isPipelineActive.get()) break
                    val recovered = attemptSeamlessReconnect()
                    if (!recovered && isPipelineActive.get()) {
                        stopInternal(
                            StreamConnectionState.Error(
                                "Conexión perdida tras varios intentos de reconexión. Tu respaldo local se guardó.",
                            ),
                        )
                        break
                    }
                }
            }
        }
        streamJobs.add(job)
    }

    private suspend fun attemptSeamlessReconnect(): Boolean {
        val settings = activeSettings ?: return false
        val profile = activeProfile ?: return false

        isReconnecting.set(true)
        rtmpQueue.clear()
        rtmpPublisher.disconnect()

        val backoffsMs = longArrayOf(1_500L, 3_000L, 5_000L, 7_000L, 10_000L, 12_000L)
        for (idx in backoffsMs.indices) {
            if (!isPipelineActive.get()) {
                isReconnecting.set(false)
                return false
            }
            val attempt = idx + 1
            _connectionState.value = StreamConnectionState.Reconnecting(attempt)
            delay(backoffsMs[idx])

            if (!isPipelineActive.get()) {
                isReconnecting.set(false)
                return false
            }
            try {
                rtmpPublisher.connect(
                    fullUrl = settings.fullEndpoint(),
                    width = profile.width,
                    height = profile.height,
                    fps = profile.fps,
                    videoBitrateBps = profile.videoBitrateBps,
                    audioBitrateBps = profile.audioBitrateBps,
                    streamTitle = activeStreamTitle,
                )
                val sps = cachedSps
                val pps = cachedPps
                if (sps != null && pps != null) {
                    rtmpPublisher.sendAvcSequenceHeader(sps, pps)
                }
                val asc = cachedAsc
                if (asc != null) {
                    rtmpPublisher.sendAacSequenceHeader(asc)
                }
                awaitingKeyframeAfterReconnect.set(true)
                runCatching { videoEncoder?.setParameters(syncFrameBundle) }
                isReconnecting.set(false)
                _connectionState.value = StreamConnectionState.Live(
                    startedAtMs = streamStartMs,
                    isSavingToDevice = isDeviceRecordingEnabled.get(),
                )
                return true
            } catch (_: Exception) {
                rtmpPublisher.disconnect()
            }
        }
        isReconnecting.set(false)
        return false
    }

    private fun launchVideoDrainLoop() {
        val job = scope.launch {
            val codec = videoEncoder ?: return@launch
            val bufferInfo = MediaCodec.BufferInfo()
            var configSent = false
            var basePtsUs = -1L
            val startWallNano = System.nanoTime()
            var lastKeyFrameMs = System.currentTimeMillis()

            while (isActive && isPipelineActive.get()) {
                // Only request a manual IDR keyframe if >= 2.0s elapsed without a natural encoder keyframe
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastKeyFrameMs >= 2_000L) {
                    lastKeyFrameMs = nowMs
                    runCatching { codec.setParameters(syncFrameBundle) }
                }

                val outIndex = try {
                    codec.dequeueOutputBuffer(bufferInfo, 40_000L)
                } catch (_: Exception) {
                    break
                }
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = codec.outputFormat
                        h264ReplayBuffer.setOutputFormat(format)
                        if (isDeviceRecordingEnabled.get()) {
                            deviceRecorder.setVideoFormat(format)
                        }
                        val spsBuf = format.getByteBuffer("csd-0")?.duplicate()?.apply { rewind() }
                        val ppsBuf = format.getByteBuffer("csd-1")?.duplicate()?.apply { rewind() }
                        if (spsBuf != null && ppsBuf != null && spsBuf.remaining() > 0 && ppsBuf.remaining() > 0) {
                            val sps = ByteArray(spsBuf.remaining()).also { spsBuf.get(it) }
                            val pps = ByteArray(ppsBuf.remaining()).also { ppsBuf.get(it) }
                            cachedSps = sps
                            cachedPps = pps
                            runCatching { rtmpPublisher.sendAvcSequenceHeader(sps, pps) }
                        }
                        configSent = true
                    }
                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val data = ByteArray(bufferInfo.size)
                            outBuf.get(data)

                            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isConfig && configSent) {
                                if (basePtsUs < 0L) basePtsUs = bufferInfo.presentationTimeUs
                                val relPtsUs = (bufferInfo.presentationTimeUs - basePtsUs).coerceAtLeast(0L)
                                val wallPtsUs = (System.nanoTime() - startWallNano) / 1_000L
                                val tsMs = (relPtsUs / 1000L).toInt().coerceAtLeast(0)
                                val isKey = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                                if (isKey) {
                                    lastKeyFrameMs = System.currentTimeMillis()
                                }

                                // Only retain rolling replay packets when instant goal replay is enabled
                                if (currentOverlay.goalReplayEnabled && !isReplayInjecting.get()) {
                                    h264ReplayBuffer.append(data, wallPtsUs, bufferInfo.flags)
                                }

                                // Zero-overhead tee into local MP4 backup (never pauses during brief network drops!)
                                if (isDeviceRecordingEnabled.get()) {
                                    deviceRecorder.writeVideoSample(data, wallPtsUs, bufferInfo.flags)
                                }

                                // Non-blocking enqueue to dedicated RTMP sender loop
                                enqueueRtmpPacket(RtmpPacket.Video(data, tsMs, isKey))
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                    }
                }
            }
        }
        streamJobs.add(job)
    }

    @SuppressLint("MissingPermission")
    private fun launchAudioPipeline(profile: VideoProfile) {
        val job = scope.launch {
            val sampleRate = 44100
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioEncoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioEncoding)
            if (minBuf <= 0) return@launch

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    channelConfig,
                    audioEncoding,
                    minBuf * 2,
                )
            }.getOrNull() ?: return@launch

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return@launch
            }

            val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, profile.audioBitrateBps)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            aCodec.configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            aCodec.start()

            audioRecord = recorder
            audioEncoder = aCodec
            recorder.startRecording()

            val pcmChunk = ByteArray(4096)
            val bufferInfo = MediaCodec.BufferInfo()
            var basePtsUs = -1L
            var ascSent = false

            while (isActive && isPipelineActive.get()) {
                val read = recorder.read(pcmChunk, 0, pcmChunk.size)
                if (read > 0) {
                    if (isMicMuted.get()) {
                        pcmChunk.fill(0, 0, read)
                    }
                    val inIdx = aCodec.dequeueInputBuffer(15_000L)
                    if (inIdx >= 0) {
                        val inBuf = aCodec.getInputBuffer(inIdx)
                        inBuf?.clear()
                        inBuf?.put(pcmChunk, 0, read)
                        aCodec.queueInputBuffer(inIdx, 0, read, System.nanoTime() / 1000L, 0)
                    }
                }

                var outIdx = aCodec.dequeueOutputBuffer(bufferInfo, 0L)
                while (outIdx != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (isDeviceRecordingEnabled.get()) {
                            deviceRecorder.setAudioFormat(aCodec.outputFormat)
                        }
                    } else if (outIdx >= 0) {
                        val outBuf = aCodec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val bytes = ByteArray(bufferInfo.size)
                            outBuf.get(bytes)

                            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (isConfig) {
                                cachedAsc = bytes
                                runCatching { rtmpPublisher.sendAacSequenceHeader(bytes) }
                                ascSent = true
                            } else if (ascSent) {
                                if (basePtsUs < 0L) basePtsUs = bufferInfo.presentationTimeUs
                                val relPtsUs = (bufferInfo.presentationTimeUs - basePtsUs).coerceAtLeast(0L)
                                val tsMs = (relPtsUs / 1000L).toInt().coerceAtLeast(0)
                                if (isDeviceRecordingEnabled.get()) {
                                    deviceRecorder.writeAudioSample(bytes, relPtsUs, bufferInfo.flags)
                                }
                                enqueueRtmpPacket(RtmpPacket.Audio(bytes, tsMs))
                            }
                        }
                        aCodec.releaseOutputBuffer(outIdx, false)
                    }
                    outIdx = aCodec.dequeueOutputBuffer(bufferInfo, 0L)
                }
            }
        }
        streamJobs.add(job)
    }

    private fun stopInternal(nextState: StreamConnectionState) {
        stopLiveStreamReplay()
        val wasRecordingLocal = isDeviceRecordingEnabled.getAndSet(false)
        isPipelineActive.set(false)
        isReconnecting.set(false)
        awaitingKeyframeAfterReconnect.set(false)
        rtmpQueue.clear()
        h264ReplayBuffer.clear()
        streamJobs.forEach { it.cancel() }
        streamJobs.clear()

        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }
        audioEncoder = null

        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }
        videoEncoder = null

        if (wasRecordingLocal) {
            val savedName = deviceRecorder.stopAndFinalize()
            if (savedName != null) {
                _lastSavedFileName.value = savedName
            }
        }

        val comp = compositor
        val renderer = overlayRenderer
        compositor = null
        overlayRenderer = null
        glHandler?.post {
            runCatching { comp?.release() }
            runCatching { renderer?.release() }
            glThread?.quitSafely()
        }
        glHandler = null
        glThread = null

        rtmpPublisher.disconnect()
        _connectionState.value = nextState
    }

    fun release() {
        stopInternal(StreamConnectionState.Idle)
        surfaceExecutor.shutdownNow()
    }
}
