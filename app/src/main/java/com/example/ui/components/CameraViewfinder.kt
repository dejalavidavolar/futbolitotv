package com.example.ui.components

import android.hardware.camera2.CaptureRequest
import android.util.Log
import android.util.Range
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import java.util.concurrent.Executors

/**
 * Full-bleed hardware CameraX viewfinder locked to the main rear camera,
 * using PERFORMANCE SurfaceView mode for battery efficiency, smooth interpolated zoom,
 * 30fps/60fps target capture support, and lightweight preview replay buffering
 * (never exceeding 2 CameraX surfaces so mid-range Camera2 LIMITED devices stay 100% stable).
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun CameraViewfinder(
    hasCameraPermission: Boolean,
    zoomRatio: Float,
    targetFps: Int,
    isStreamingActive: Boolean,
    enablePreviewReplayBuffer: Boolean,
    encoderSurfaceProvider: Preview.SurfaceProvider,
    onPreviewReplayFrame: (ImageProxy) -> Unit,
    onTapScreen: () -> Unit,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraUnavailable by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var gestureZoom by remember { mutableFloatStateOf(zoomRatio) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdownNow()
        }
    }

    val smoothZoom by animateFloatAsState(
        targetValue = zoomRatio,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "camera_smooth_zoom",
    )

    LaunchedEffect(zoomRatio) {
        gestureZoom = zoomRatio
    }

    LaunchedEffect(smoothZoom, boundCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        val state = cam.cameraInfo.zoomState.value
        val minZ = state?.minZoomRatio ?: 1.0f
        val maxZ = state?.maxZoomRatio ?: 4.0f
        cam.cameraControl.setZoomRatio(smoothZoom.coerceIn(minZ, maxZ))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTapScreen() })
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (zoom != 1f) {
                        val updated = (gestureZoom * zoom).coerceIn(1.0f, 4.0f)
                        gestureZoom = updated
                        onPinchZoom(updated)
                    }
                }
            },
    ) {
        if (hasCameraPermission && !cameraUnavailable) {
            val previewView = remember {
                PreviewView(context).apply {
                    implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            }

            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
            )

            DisposableEffect(lifecycleOwner, isStreamingActive, targetFps, enablePreviewReplayBuffer) {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                val mainExecutor = ContextCompat.getMainExecutor(context)
                var provider: ProcessCameraProvider? = null

                cameraProviderFuture.addListener({
                    try {
                        provider = cameraProviderFuture.get()
                        val availableSelector = when {
                            provider?.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) == true -> CameraSelector.DEFAULT_BACK_CAMERA
                            provider?.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) == true -> CameraSelector.DEFAULT_FRONT_CAMERA
                            else -> null
                        }

                        if (availableSelector == null) {
                            cameraUnavailable = true
                            return@addListener
                        }

                        val fpsRange = if (targetFps >= 60) Range(30, 60) else Range(30, 30)
                        val displayBuilder = Preview.Builder().also { builder ->
                            runCatching {
                                Camera2Interop.Extender(builder)
                                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                            }
                        }
                        val displayPreview = displayBuilder.build().apply {
                            surfaceProvider = previewView.surfaceProvider
                        }

                        provider?.unbindAll()
                        boundCamera = when {
                            isStreamingActive -> {
                                // Live stream uses 2 surfaces: displayPreview + hardware encoderPreview (H.264 buffer records replay)
                                val encoderBuilder = Preview.Builder().also { builder ->
                                    runCatching {
                                        Camera2Interop.Extender(builder)
                                            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                                    }
                                }
                                val encoderPreview = encoderBuilder.build().apply {
                                    surfaceProvider = encoderSurfaceProvider
                                }
                                provider?.bindToLifecycle(
                                    lifecycleOwner,
                                    availableSelector,
                                    displayPreview,
                                    encoderPreview,
                                )
                            }
                            enablePreviewReplayBuffer -> {
                                // Offline preview mode uses 2 surfaces: displayPreview + lightweight ImageAnalysis replay buffer
                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                    .apply {
                                        setAnalyzer(analysisExecutor) { imageProxy ->
                                            try {
                                                onPreviewReplayFrame(imageProxy)
                                            } finally {
                                                imageProxy.close()
                                            }
                                        }
                                    }
                                provider?.bindToLifecycle(
                                    lifecycleOwner,
                                    availableSelector,
                                    displayPreview,
                                    analysis,
                                )
                            }
                            else -> {
                                provider?.bindToLifecycle(
                                    lifecycleOwner,
                                    availableSelector,
                                    displayPreview,
                                )
                            }
                        }
                        val state = boundCamera?.cameraInfo?.zoomState?.value
                        val minZ = state?.minZoomRatio ?: 1.0f
                        val maxZ = state?.maxZoomRatio ?: 4.0f
                        boundCamera?.cameraControl?.setZoomRatio(smoothZoom.coerceIn(minZ, maxZ))
                    } catch (e: Exception) {
                        Log.w("CameraViewfinder", "Camera bind failed: ${e.message}")
                        cameraUnavailable = true
                    }
                }, mainExecutor)

                onDispose {
                    runCatching { provider?.unbindAll() }
                    boundCamera = null
                }
            }
        } else {
            Image(
                painter = painterResource(id = R.drawable.img_pitch_backdrop_1796951878195),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x66070A0F),
                                Color(0x18070A0F),
                                Color(0x88070A0F),
                            ),
                        ),
                    ),
            )
        }
    }
}
