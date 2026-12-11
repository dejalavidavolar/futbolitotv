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
import android.view.Surface
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import com.example.model.MatchState
import com.example.model.OverlayConfig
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Hardware-accelerated broadcast & local MP4 recording engine for YouTube RTMP/RTMPS.
 * Supports:
 * - Live YouTube RTMP streaming (with optional simultaneous zero-overhead MP4 saving to device)
 * - Standalone offline MP4 match recording to Movies/Sueños TV (with full overlays & replays!)
 * - Exact 10-15s H.264 instant goal replay buffer with periodic 1s IDR sync frames
 */
class LiveBroadcastEngine(
    private val appContext: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rtmpPublisher = RtmpPublisher()
    private val h264ReplayBuffer = H264ReplayRingBuffer()
    private val deviceRecorder = LocalDeviceVideoRecorder(appContext)
    private val syncFrameBundle = Bundle().apply {
        putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
    }

    private val _connectionState = MutableStateFlow<StreamConnectionState>(StreamConnectionState.Idle)
    val connectionState: StateFlow<StreamConnectionState> = _connectionState.asStateFlow()

    private val _lastSavedFileName = MutableStateFlow<String?>(null)
    val lastSavedFileName: StateFlow<String?> = _lastSavedFileName.asStateFlow()

    private val isPipelineActive = AtomicBoolean(false)
    private val isRtmpEnabled = AtomicBoolean(false)
    private val isDeviceRecordingEnabled = AtomicBoolean(false)
    private val isMicMuted = AtomicBoolean(false)
    private val isReplayInjecting = AtomicBoolean(false)
    private val overlayVersion = AtomicLong(0L)
    private val framesEncodedWindow = AtomicInteger(0)
    private val droppedFramesCount = AtomicInteger(0)

    private var currentMatch = MatchState()
    private var currentOverlay = OverlayConfig()

    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var compositor: EglOverlayCompositor? = null
    private var overlayRenderer: OverlayBitmapRenderer? = null
    private var streamReplayPlayer: MediaPlayer? = null
    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null
    private var pendingSurfaceRequest: SurfaceRequest? = null
    private val surfaceExecutor = Executors.newSingleThreadExecutor()

    private var streamJobs = mutableListOf<Job>()
    private var streamStartMs = 0L

    val encoderSurfaceProvider: Preview.SurfaceProvider = Preview.SurfaceProvider { request ->
        pendingSurfaceRequest = request
        provideCameraSurfaceIfReady()
    }

    fun isCurrentlyRunning(): Boolean = isPipelineActive.get()

    fun clearSavedNotice() {
        _lastSavedFileName.value = null
    }

    fun setMicMuted(muted: Boolean) {
        isMicMuted.set(muted)
    }

    fun updateOverlayState(match: MatchState, overlay: OverlayConfig) {
        currentMatch = match
        currentOverlay = overlay
        val renderer = overlayRenderer
        if (renderer != null && isPipelineActive.get()) {
            glHandler?.post {
                renderer.render(match, overlay)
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
        if (!isPipelineActive.get() || replaySurface == null || !mp4File.exists()) {
            return
        }
        stopLiveStreamReplay()
        runCatching {
            val player = MediaPlayer().apply {
                setDataSource(mp4File.absolutePath)
                setVolume(0f, 0f)
                setSurface(replaySurface)
                setOnCompletionListener {
                    stopLiveStreamReplay()
                    onCompleted()
                }
                setOnErrorListener { _, _, _ ->
                    stopLiveStreamReplay()
                    onCompleted()
                    true
                }
                prepare()
            }
            streamReplayPlayer = player
            isReplayInjecting.set(true)
            player.start()
        }.onFailure {
            stopLiveStreamReplay()
            onCompleted()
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

        val job = scope.launch {
            try {
                rtmpPublisher.connect(
                    fullUrl = settings.fullEndpoint(),
                    width = profile.width,
                    height = profile.height,
                    fps = profile.fps,
                    videoBitrateBps = profile.videoBitrateBps,
                    audioBitrateBps = profile.audioBitrateBps,
                )

                val recordLocal = settings.saveRecordingToDevice && deviceRecorder.start()
                isRtmpEnabled.set(true)
                isDeviceRecordingEnabled.set(recordLocal)

                setupHardwarePipeline(profile)
                isPipelineActive.set(true)
                streamStartMs = System.currentTimeMillis()
                framesEncodedWindow.set(0)
                droppedFramesCount.set(0)
                _connectionState.value = StreamConnectionState.Live(
                    startedAtMs = streamStartMs,
                    isLocalOnly = false,
                    isSavingToDevice = recordLocal,
                )

                launchVideoDrainLoop()
                launchAudioPipeline(profile)
                launchTelemetryLoop()
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() }
                    ?: "No se pudo conectar por RTMP. Verifica tu conexión y clave de transmisión."
                stopInternal(StreamConnectionState.Error(msg))
            }
        }
        streamJobs.add(job)
    }

    /**
     * Starts standalone offline MP4 recording directly to Movies/Sueños TV with scoreboard,
     * watermark, and instant goal replays burned in (zero internet or RTMP key needed).
     */
    fun startLocalRecording(profile: VideoProfile, match: MatchState, overlay: OverlayConfig) {
        if (isPipelineActive.get()) return
        currentMatch = match
        currentOverlay = overlay
        h264ReplayBuffer.clear()
        _lastSavedFileName.value = null
        _connectionState.value = StreamConnectionState.Connecting

        val job = scope.launch {
            try {
                val startedRecorder = deviceRecorder.start()
                if (!startedRecorder) {
                    stopInternal(StreamConnectionState.Error("No se pudo crear el archivo de video en el dispositivo."))
                    return@launch
                }
                isRtmpEnabled.set(false)
                isDeviceRecordingEnabled.set(true)

                setupHardwarePipeline(profile)
                isPipelineActive.set(true)
                streamStartMs = System.currentTimeMillis()
                framesEncodedWindow.set(0)
                droppedFramesCount.set(0)
                _connectionState.value = StreamConnectionState.Live(
                    startedAtMs = streamStartMs,
                    isLocalOnly = true,
                    isSavingToDevice = true,
                )

                launchVideoDrainLoop()
                launchAudioPipeline(profile)
                launchTelemetryLoop()
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() }
                    ?: "No se pudo iniciar la grabación en el dispositivo."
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
        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, profile.width, profile.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, profile.videoBitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, profile.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        vCodec.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface: Surface = vCodec.createInputSurface()
        vCodec.start()
        videoEncoder = vCodec

        val renderer = OverlayBitmapRenderer(appContext, profile.width, profile.height).apply {
            render(currentMatch, currentOverlay)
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
                        comp.drawFrame(renderer.bitmap, overlayVersion.get(), nowNs)
                    }.onFailure {
                        droppedFramesCount.incrementAndGet()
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
                        comp.drawReplayFrame(renderer.bitmap, overlayVersion.get(), nowNs)
                    }.onFailure {
                        droppedFramesCount.incrementAndGet()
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
        val request = pendingSurfaceRequest ?: return
        val surface = compositor?.cameraInputSurface ?: return
        pendingSurfaceRequest = null
        request.provideSurface(surface, surfaceExecutor) {
            // Surface released by CameraX
        }
    }

    private fun launchVideoDrainLoop() {
        val job = scope.launch {
            val codec = videoEncoder ?: return@launch
            val bufferInfo = MediaCodec.BufferInfo()
            var configSent = false
            var basePtsUs = -1L
            val startWallNano = System.nanoTime()
            var lastSyncRequestMs = System.currentTimeMillis()

            while (isActive && isPipelineActive.get()) {
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastSyncRequestMs >= 1_000L) {
                    lastSyncRequestMs = nowMs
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
                        if (isRtmpEnabled.get()) {
                            val spsBuf = format.getByteBuffer("csd-0")
                            val ppsBuf = format.getByteBuffer("csd-1")
                            if (spsBuf != null && ppsBuf != null) {
                                val sps = ByteArray(spsBuf.remaining()).also { spsBuf.get(it) }
                                val pps = ByteArray(ppsBuf.remaining()).also { ppsBuf.get(it) }
                                runCatching { rtmpPublisher.sendAvcSequenceHeader(sps, pps) }
                            }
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

                                // Record live packets into rolling 10-15s replay buffer with accurate wall-clock PTS
                                if (!isReplayInjecting.get()) {
                                    h264ReplayBuffer.append(data, wallPtsUs, bufferInfo.flags)
                                }

                                // Zero-overhead tee into local MP4 recording if enabled
                                if (isDeviceRecordingEnabled.get()) {
                                    deviceRecorder.writeVideoSample(data, wallPtsUs, bufferInfo.flags)
                                }

                                if (isRtmpEnabled.get()) {
                                    try {
                                        rtmpPublisher.sendVideoFrame(data, tsMs, isKey)
                                    } catch (e: Exception) {
                                        stopInternal(StreamConnectionState.Error("Conexión perdida por RTMP: ${e.message ?: "error de red"}"))
                                        break
                                    }
                                }
                                framesEncodedWindow.incrementAndGet()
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

            val pcmChunk = ByteArray(2048)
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
                                if (isRtmpEnabled.get()) {
                                    runCatching { rtmpPublisher.sendAacSequenceHeader(bytes) }
                                }
                                ascSent = true
                            } else if (ascSent) {
                                if (basePtsUs < 0L) basePtsUs = bufferInfo.presentationTimeUs
                                val relPtsUs = (bufferInfo.presentationTimeUs - basePtsUs).coerceAtLeast(0L)
                                val tsMs = (relPtsUs / 1000L).toInt().coerceAtLeast(0)
                                if (isDeviceRecordingEnabled.get()) {
                                    deviceRecorder.writeAudioSample(bytes, relPtsUs, bufferInfo.flags)
                                }
                                if (isRtmpEnabled.get()) {
                                    runCatching { rtmpPublisher.sendAudioFrame(bytes, tsMs) }
                                }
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

    private fun launchTelemetryLoop() {
        val job = scope.launch {
            while (isActive && isPipelineActive.get()) {
                delay(1_000L)
                val bytes = if (isRtmpEnabled.get()) rtmpPublisher.consumeBytesSent() else 0L
                val kbps = ((bytes * 8L) / 1000L).toInt()
                val fps = framesEncodedWindow.getAndSet(0)
                _connectionState.value = StreamConnectionState.Live(
                    startedAtMs = streamStartMs,
                    bitrateKbps = kbps,
                    fps = fps,
                    droppedFrames = droppedFramesCount.get(),
                    isLocalOnly = !isRtmpEnabled.get(),
                    isSavingToDevice = isDeviceRecordingEnabled.get(),
                )
            }
        }
        streamJobs.add(job)
    }

    private fun stopInternal(nextState: StreamConnectionState) {
        stopLiveStreamReplay()
        val wasRecordingLocal = isDeviceRecordingEnabled.getAndSet(false)
        val wasRtmp = isRtmpEnabled.getAndSet(false)
        isPipelineActive.set(false)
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

        if (wasRtmp) {
            rtmpPublisher.disconnect()
        }
        _connectionState.value = nextState
    }

    fun release() {
        stopInternal(StreamConnectionState.Idle)
        surfaceExecutor.shutdownNow()
    }
}
