package com.example.ui.components

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.model.VideoProfile
import com.example.ui.theme.PitchEmerald
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

private data class FocusReticleEvent(
    val id: Long,
    val position: Offset,
    val locked: Boolean = false,
)

/**
 * Full-bleed native-grade CameraX viewfinder locked to the main rear camera:
 * - Native Camera2 ISP quality: CONTINUOUS_VIDEO autofocus, hardware OIS & EIS/Preview stabilization,
 *   HIGH_QUALITY noise reduction & edge sharpness, AUTO AWB & antibanding (natural un-filtered look)
 * - Full-HD (1080p) sensor capture so 720p streams benefit from crisp optical supersampling
 * - Tap-to-focus & AE metering anywhere on the viewfinder with zero-recomposition animated reticle
 * - Smooth pinch & preset zoom interpolation
 * - Native-resolution hardware H.264 instant replay buffer matching the selected VideoProfile
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun CameraViewfinder(
    hasCameraPermission: Boolean,
    zoomRatio: Float,
    videoProfile: VideoProfile,
    isStreamingActive: Boolean,
    enablePreviewReplayBuffer: Boolean,
    encoderSurfaceProvider: Preview.SurfaceProvider,
    previewReplaySurfaceProvider: Preview.SurfaceProvider,
    onStartPreviewReplay: (VideoProfile) -> Unit,
    onStopPreviewReplay: () -> Unit,
    onDisplayRotationChanged: (Int) -> Unit,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraUnavailable by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var activeDisplayPreview by remember { mutableStateOf<Preview?>(null) }
    var activeSecondaryPreview by remember { mutableStateOf<Preview?>(null) }
    var gestureZoom by remember { mutableFloatStateOf(zoomRatio) }
    var focusReticle by remember { mutableStateOf<FocusReticleEvent?>(null) }
    var focusSeq by remember { mutableLongStateOf(0L) }

    val smoothZoom by animateFloatAsState(
        targetValue = zoomRatio,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(hasCameraPermission, cameraUnavailable, boundCamera) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        if (!hasCameraPermission || cameraUnavailable) return@detectTapGestures
                        val cam = boundCamera ?: return@detectTapGestures
                        val eventId = ++focusSeq
                        focusReticle = FocusReticleEvent(id = eventId, position = tapOffset, locked = false)
                        runCatching {
                            val meteringPoint = previewView.meteringPointFactory.createPoint(
                                tapOffset.x,
                                tapOffset.y,
                            )
                            val action = FocusMeteringAction.Builder(
                                meteringPoint,
                                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
                            )
                                .setAutoCancelDuration(5, TimeUnit.SECONDS)
                                .build()
                            val future = cam.cameraControl.startFocusAndMetering(action)
                            val mainExec = ContextCompat.getMainExecutor(context)
                            future.addListener({
                                val success = runCatching { future.get().isFocusSuccessful }.getOrDefault(false)
                                if (success && focusReticle?.id == eventId) {
                                    focusReticle = focusReticle?.copy(locked = true)
                                }
                            }, mainExec)
                        }
                    },
                )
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
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
            )

            // Listen to live sensorLandscape flips (ROTATION_90 <-> ROTATION_270) without restarting camera
            DisposableEffect(context, previewView) {
                val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                fun readLandscapeRotation(): Int {
                    val rot = previewView.display?.rotation
                        ?: dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation
                    return if (rot == Surface.ROTATION_270) Surface.ROTATION_270 else Surface.ROTATION_90
                }
                val initialRot = readLandscapeRotation()
                onDisplayRotationChanged(initialRot)

                val listener = object : DisplayManager.DisplayListener {
                    override fun onDisplayAdded(displayId: Int) = Unit
                    override fun onDisplayRemoved(displayId: Int) = Unit
                    override fun onDisplayChanged(displayId: Int) {
                        val rot = readLandscapeRotation()
                        onDisplayRotationChanged(rot)
                        activeDisplayPreview?.targetRotation = rot
                        activeSecondaryPreview?.targetRotation = rot
                    }
                }
                dm?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
                onDispose {
                    dm?.unregisterDisplayListener(listener)
                }
            }

            DisposableEffect(lifecycleOwner, isStreamingActive, videoProfile, enablePreviewReplayBuffer) {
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

                        val fpsRange = if (videoProfile.fps >= 60) Range(30, 60) else Range(30, 30)
                        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                        val rawRot = previewView.display?.rotation
                            ?: dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation
                        val displayRotation = if (rawRot == Surface.ROTATION_270) {
                            Surface.ROTATION_270
                        } else {
                            Surface.ROTATION_90
                        }
                        onDisplayRotationChanged(displayRotation)

                        // Request Full-HD (1080p) sensor capture even for 720p streams so the ISP runs in
                        // high-clarity mode and OpenGL ES supersamples smoothly down to 720p with natural optics.
                        val sensorResolutionSelector = ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(maxOf(videoProfile.width, 1920), maxOf(videoProfile.height, 1080)),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                ),
                            )
                            .build()

                        fun configureNativeVideoIsp(builder: Preview.Builder) {
                            runCatching {
                                Camera2Interop.Extender(builder)
                                    .setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                    .setCaptureRequestOption(
                                        CaptureRequest.CONTROL_AF_MODE,
                                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO,
                                    )
                                    .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                                    .setCaptureRequestOption(
                                        CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,
                                        CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO,
                                    )
                                    .setCaptureRequestOption(
                                        CaptureRequest.NOISE_REDUCTION_MODE,
                                        CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY,
                                    )
                                    .setCaptureRequestOption(
                                        CaptureRequest.EDGE_MODE,
                                        CaptureRequest.EDGE_MODE_HIGH_QUALITY,
                                    )
                                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                            }
                        }

                        val displayBuilder = Preview.Builder()
                            .setTargetRotation(displayRotation)
                            .setResolutionSelector(sensorResolutionSelector)
                            .also(::configureNativeVideoIsp)
                        val displayPreview = displayBuilder.build().apply {
                            surfaceProvider = previewView.surfaceProvider
                        }
                        activeDisplayPreview = displayPreview

                        provider?.unbindAll()
                        boundCamera = when {
                            isStreamingActive -> {
                                onStopPreviewReplay()
                                val encoderBuilder = Preview.Builder()
                                    .setTargetRotation(displayRotation)
                                    .setResolutionSelector(sensorResolutionSelector)
                                    .also(::configureNativeVideoIsp)
                                val encoderPreview = encoderBuilder.build().apply {
                                    surfaceProvider = encoderSurfaceProvider
                                }
                                activeSecondaryPreview = encoderPreview
                                provider?.bindToLifecycle(
                                    lifecycleOwner,
                                    availableSelector,
                                    displayPreview,
                                    encoderPreview,
                                )
                            }
                            enablePreviewReplayBuffer -> {
                                onStartPreviewReplay(videoProfile)
                                val replayBuilder = Preview.Builder()
                                    .setTargetRotation(displayRotation)
                                    .setResolutionSelector(sensorResolutionSelector)
                                    .also(::configureNativeVideoIsp)
                                val replayPreview = replayBuilder.build().apply {
                                    surfaceProvider = previewReplaySurfaceProvider
                                }
                                activeSecondaryPreview = replayPreview
                                provider?.bindToLifecycle(
                                    lifecycleOwner,
                                    availableSelector,
                                    displayPreview,
                                    replayPreview,
                                )
                            }
                            else -> {
                                onStopPreviewReplay()
                                activeSecondaryPreview = null
                                provider?.bindToLifecycle(
                                    lifecycleOwner,
                                    availableSelector,
                                    displayPreview,
                                )
                            }
                        }

                        boundCamera?.let { cam ->
                            applyHardwareVideoStabilization(cam)
                            val state = cam.cameraInfo.zoomState.value
                            val minZ = state?.minZoomRatio ?: 1.0f
                            val maxZ = state?.maxZoomRatio ?: 4.0f
                            cam.cameraControl.setZoomRatio(smoothZoom.coerceIn(minZ, maxZ))
                        }
                    } catch (e: Exception) {
                        Log.w("CameraViewfinder", "Camera bind failed: ${e.message}")
                        cameraUnavailable = true
                    }
                }, mainExecutor)

                onDispose {
                    runCatching { provider?.unbindAll() }
                    onStopPreviewReplay()
                    boundCamera = null
                    activeDisplayPreview = null
                    activeSecondaryPreview = null
                }
            }

            // Tap-to-focus visual reticle (zero per-frame recompositions)
            focusReticle?.let { event ->
                TapFocusReticleOverlay(
                    event = event,
                    onFinished = {
                        if (focusReticle?.id == event.id) {
                            focusReticle = null
                        }
                    },
                )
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

/**
 * Safely enables native hardware video stabilization (PREVIEW_STABILIZATION on API 33+ or EIS ON)
 * and Optical Image Stabilization (OIS) whenever supported by the device camera sensor.
 */
@OptIn(ExperimentalCamera2Interop::class)
private fun applyHardwareVideoStabilization(camera: Camera) {
    runCatching {
        val c2Info = Camera2CameraInfo.from(camera.cameraInfo)
        val c2Control = Camera2CameraControl.from(camera.cameraControl)
        val optionsBuilder = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO,
            )

        val videoStabModes = c2Info.getCameraCharacteristic(
            CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES,
        )
        if (videoStabModes != null) {
            val previewStabSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                videoStabModes.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION)
            when {
                previewStabSupported -> {
                    optionsBuilder.setCaptureRequestOption(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION,
                    )
                }
                videoStabModes.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON) -> {
                    optionsBuilder.setCaptureRequestOption(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON,
                    )
                }
            }
        }

        val oisModes = c2Info.getCameraCharacteristic(
            CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION,
        )
        if (oisModes?.contains(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON) == true) {
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON,
            )
        }

        c2Control.addCaptureRequestOptions(optionsBuilder.build())
    }
}

/**
 * Crisp broadcast-camera tap-to-focus reticle rendered strictly on Draw/GPU phase (0 recompositions).
 */
@Composable
private fun TapFocusReticleOverlay(
    event: FocusReticleEvent,
    onFinished: () -> Unit,
) {
    val scaleAnim = remember(event.id) { Animatable(1.38f) }
    val alphaAnim = remember(event.id) { Animatable(0f) }

    LaunchedEffect(event.id) {
        alphaAnim.snapTo(1f)
        scaleAnim.animateTo(
            targetValue = 1.0f,
            animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
        )
        delay(820L)
        alphaAnim.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 260, easing = LinearEasing),
        )
        onFinished()
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .testTag("camera_focus_reticle"),
    ) {
        val alpha = alphaAnim.value.coerceIn(0f, 1f)
        if (alpha <= 0.01f) return@Canvas
        val s = scaleAnim.value
        val center = event.position
        val radius = 32.dp.toPx() * s
        val tickLen = 6.dp.toPx()
        val ringColor = if (event.locked) PitchEmerald else Color.White

        // Subtle dark outer halo for contrast on bright pitch grass
        drawCircle(
            color = Color.Black.copy(alpha = 0.32f * alpha),
            radius = radius,
            center = center,
            style = Stroke(width = 3.2.dp.toPx()),
        )
        // Main crisp focus ring
        drawCircle(
            color = ringColor.copy(alpha = 0.92f * alpha),
            radius = radius,
            center = center,
            style = Stroke(width = 1.6.dp.toPx()),
        )
        // 4 subtle inward broadcast ticks (N, S, E, W)
        val strokePx = 1.5.dp.toPx()
        drawLine(
            color = ringColor.copy(alpha = 0.92f * alpha),
            start = Offset(center.x, center.y - radius),
            end = Offset(center.x, center.y - radius + tickLen),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = ringColor.copy(alpha = 0.92f * alpha),
            start = Offset(center.x, center.y + radius),
            end = Offset(center.x, center.y + radius - tickLen),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = ringColor.copy(alpha = 0.92f * alpha),
            start = Offset(center.x - radius, center.y),
            end = Offset(center.x - radius + tickLen, center.y),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = ringColor.copy(alpha = 0.92f * alpha),
            start = Offset(center.x + radius, center.y),
            end = Offset(center.x + radius - tickLen, center.y),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
        // Center dot
        drawCircle(
            color = ringColor.copy(alpha = 0.85f * alpha),
            radius = 2.2.dp.toPx(),
            center = center,
        )
    }
}
