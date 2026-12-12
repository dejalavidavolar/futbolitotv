package com.example.ui.components

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.ReplayPlaybackState

/**
 * Full-bleed native-HD hardware replay video player layered cleanly over CameraViewfinder
 * and beneath BroadcastOverlayLayer whenever a 10-15s goal replay is active.
 */
@Composable
fun ReplayVideoOverlay(
    replayState: ReplayPlaybackState,
    isLiveStreaming: Boolean,
    onPrepareExitWipe: (replayId: Long) -> Unit,
    onReplayFinished: (replayId: Long, fromLocalPreviewError: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (replayState) {
        ReplayPlaybackState.Idle -> Unit
        is ReplayPlaybackState.PlayingMp4 -> {
            Mp4ReplayPlayerView(
                replayId = replayState.id,
                filePath = replayState.filePath,
                isLiveStreaming = isLiveStreaming,
                onPrepareExitWipe = { onPrepareExitWipe(replayState.id) },
                onFinished = { isError -> onReplayFinished(replayState.id, isError) },
                modifier = modifier,
            )
        }
    }
}

private fun applyCenterCropTransform(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
    val viewRatio = viewWidth.toFloat() / viewHeight.toFloat()
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    var scaleX = 1f
    var scaleY = 1f
    if (videoRatio > viewRatio) {
        scaleX = videoRatio / viewRatio
    } else {
        scaleY = viewRatio / videoRatio
    }
    val matrix = Matrix().apply {
        setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    }
    textureView.setTransform(matrix)
}

@Composable
private fun Mp4ReplayPlayerView(
    replayId: Long,
    filePath: String,
    isLiveStreaming: Boolean,
    onPrepareExitWipe: () -> Unit,
    onFinished: (fromLocalPreviewError: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var mediaPlayer by remember(replayId) { mutableStateOf<MediaPlayer?>(null) }
    val wipeHandler = remember(replayId) { android.os.Handler(android.os.Looper.getMainLooper()) }
    var scheduledWipeRunnable by remember(replayId) { mutableStateOf<Runnable?>(null) }

    DisposableEffect(replayId) {
        onDispose {
            scheduledWipeRunnable?.let { wipeHandler.removeCallbacks(it) }
            scheduledWipeRunnable = null
            mediaPlayer?.let { mp ->
                runCatching { if (mp.isPlaying) mp.stop() }
                runCatching { mp.release() }
            }
            mediaPlayer = null
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    var lastVideoW = 0
                    var lastVideoH = 0
                    val selfView = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            val surface = Surface(st)
                            runCatching {
                                val mp = MediaPlayer().apply {
                                    setDataSource(filePath)
                                    setVolume(0f, 0f)
                                    setSurface(surface)
                                    setOnVideoSizeChangedListener { _, vw, vh ->
                                        lastVideoW = vw
                                        lastVideoH = vh
                                        applyCenterCropTransform(selfView, selfView.width, selfView.height, vw, vh)
                                    }
                                    setOnPreparedListener { readyPlayer ->
                                        lastVideoW = readyPlayer.videoWidth
                                        lastVideoH = readyPlayer.videoHeight
                                        applyCenterCropTransform(selfView, selfView.width, selfView.height, lastVideoW, lastVideoH)
                                        runCatching { readyPlayer.start() }.onFailure {
                                            onFinished(true)
                                            return@setOnPreparedListener
                                        }
                                        if (!isLiveStreaming) {
                                            val realDurMs = readyPlayer.duration.toLong().coerceAtLeast(1_500L)
                                            val leadMs = (realDurMs - 430L).coerceAtLeast(500L)
                                            val wipeRun = Runnable { onPrepareExitWipe() }
                                            scheduledWipeRunnable?.let { wipeHandler.removeCallbacks(it) }
                                            scheduledWipeRunnable = wipeRun
                                            wipeHandler.postDelayed(wipeRun, leadMs)
                                        }
                                    }
                                    setOnCompletionListener {
                                        if (!isLiveStreaming) {
                                            onFinished(false)
                                        }
                                    }
                                    setOnErrorListener { _, _, _ ->
                                        onFinished(true)
                                        true
                                    }
                                    prepareAsync()
                                }
                                mediaPlayer = mp
                            }.onFailure {
                                runCatching { surface.release() }
                                onFinished(true)
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            applyCenterCropTransform(selfView, width, height, lastVideoW, lastVideoH)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            scheduledWipeRunnable?.let { wipeHandler.removeCallbacks(it) }
                            scheduledWipeRunnable = null
                            mediaPlayer?.let { mp ->
                                runCatching { if (mp.isPlaying) mp.stop() }
                                runCatching { mp.release() }
                            }
                            mediaPlayer = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
