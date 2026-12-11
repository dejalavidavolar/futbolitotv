package com.example.ui.components

import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.ReplayPlaybackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Full-bleed native-HD hardware replay video player layered cleanly over CameraViewfinder
 * and beneath BroadcastOverlayLayer whenever a 10-15s goal replay is active.
 */
@Composable
fun ReplayVideoOverlay(
    replayState: ReplayPlaybackState,
    onReplayFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (replayState) {
        ReplayPlaybackState.Idle -> Unit
        is ReplayPlaybackState.PlayingMp4 -> {
            Mp4ReplayPlayerView(
                replayId = replayState.id,
                filePath = replayState.filePath,
                onFinished = { onReplayFinished(replayState.id) },
                modifier = modifier,
            )
        }
        is ReplayPlaybackState.PlayingFrames -> {
            FramesReplayPlayerView(
                replayState = replayState,
                onFinished = { onReplayFinished(replayState.id) },
                modifier = modifier,
            )
        }
    }
}

/**
 * Applies a center-crop Matrix transform to [textureView] so the recorded 16:9 HD/FHD
 * video fills the screen identically to CameraX's FILL_CENTER PreviewView with zero stretching.
 */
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
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var mediaPlayer by remember(replayId) { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(replayId) {
        onDispose {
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
                                    setOnCompletionListener { onFinished() }
                                    setOnErrorListener { _, _, _ ->
                                        onFinished()
                                        true
                                    }
                                    prepare()
                                    lastVideoW = videoWidth
                                    lastVideoH = videoHeight
                                    applyCenterCropTransform(selfView, width, height, videoWidth, videoHeight)
                                    start()
                                }
                                mediaPlayer = mp
                            }.onFailure {
                                runCatching { surface.release() }
                                onFinished()
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            applyCenterCropTransform(selfView, width, height, lastVideoW, lastVideoH)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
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

@Composable
private fun FramesReplayPlayerView(
    replayState: ReplayPlaybackState.PlayingFrames,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var currentBitmap by remember(replayState.id) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(replayState.id) {
        val frames = replayState.frames
        if (frames.isEmpty()) {
            onFinished()
            return@LaunchedEffect
        }
        val firstTs = frames.first().timestampMs
        val playbackStartMs = System.currentTimeMillis()

        for (frame in frames) {
            val targetElapsedMs = (frame.timestampMs - firstTs).coerceAtLeast(0L)
            val currentElapsedMs = System.currentTimeMillis() - playbackStartMs
            val waitMs = targetElapsedMs - currentElapsedMs
            if (waitMs > 4L) {
                delay(waitMs.coerceAtMost(250L))
            }
            val decoded = withContext(Dispatchers.Default) {
                runCatching {
                    BitmapFactory.decodeByteArray(frame.jpegBytes, 0, frame.jpegBytes.size)?.asImageBitmap()
                }.getOrNull()
            }
            if (decoded != null) {
                currentBitmap = decoded
            }
        }
        delay(220L)
        onFinished()
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        currentBitmap?.let { bmp ->
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
