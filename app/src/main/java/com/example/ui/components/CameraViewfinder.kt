package com.example.ui.components

import android.util.Log
import android.view.ViewGroup
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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

/**
 * Full-bleed hardware CameraX viewfinder with PERFORMANCE SurfaceView mode for lower battery draw,
 * pinch-to-zoom, tap-to-toggle minimalist HUD, and seamless dual-preview binding for live RTMP encoding.
 */
@Composable
fun CameraViewfinder(
    hasCameraPermission: Boolean,
    useFrontCamera: Boolean,
    zoomRatio: Float,
    isStreamingActive: Boolean,
    encoderSurfaceProvider: Preview.SurfaceProvider,
    onTapScreen: () -> Unit,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraUnavailable by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var currentZoom by remember { mutableStateOf(zoomRatio) }

    LaunchedEffect(zoomRatio) {
        currentZoom = zoomRatio
        boundCamera?.cameraControl?.setZoomRatio(zoomRatio)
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
                        val updated = (currentZoom * zoom).coerceIn(1.0f, 4.0f)
                        currentZoom = updated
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

            DisposableEffect(lifecycleOwner, useFrontCamera, isStreamingActive) {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                val mainExecutor = ContextCompat.getMainExecutor(context)
                var provider: ProcessCameraProvider? = null

                cameraProviderFuture.addListener({
                    try {
                        provider = cameraProviderFuture.get()
                        val selector = if (useFrontCamera) {
                            CameraSelector.DEFAULT_FRONT_CAMERA
                        } else {
                            CameraSelector.DEFAULT_BACK_CAMERA
                        }

                        val availableSelector = when {
                            provider?.hasCamera(selector) == true -> selector
                            provider?.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) == true -> CameraSelector.DEFAULT_BACK_CAMERA
                            provider?.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) == true -> CameraSelector.DEFAULT_FRONT_CAMERA
                            else -> null
                        }

                        if (availableSelector == null) {
                            cameraUnavailable = true
                            return@addListener
                        }

                        val displayPreview = Preview.Builder().build().apply {
                            surfaceProvider = previewView.surfaceProvider
                        }

                        provider?.unbindAll()
                        boundCamera = if (isStreamingActive) {
                            val encoderPreview = Preview.Builder().build().apply {
                                surfaceProvider = encoderSurfaceProvider
                            }
                            provider?.bindToLifecycle(
                                lifecycleOwner,
                                availableSelector,
                                displayPreview,
                                encoderPreview,
                            )
                        } else {
                            provider?.bindToLifecycle(
                                lifecycleOwner,
                                availableSelector,
                                displayPreview,
                            )
                        }
                        boundCamera?.cameraControl?.setZoomRatio(zoomRatio)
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
            // Floodlit night Fútbol 7 pitch preview backdrop while camera permission is pending or unavailable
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
