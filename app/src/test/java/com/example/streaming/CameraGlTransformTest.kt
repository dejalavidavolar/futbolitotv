package com.example.streaming

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Exhaustive OpenGL ES 4x4 texture-coordinate verification for [CameraGlTransform].
 *
 * OpenGL quad convention used by both [EglOverlayCompositor] and [EglCameraPassThrough]:
 * - Screen TOP-LEFT     = (0, 1)
 * - Screen TOP-RIGHT    = (1, 1)
 * - Screen BOTTOM-LEFT  = (0, 0)
 * - Screen BOTTOM-RIGHT = (1, 0)
 *
 * Raw landscape sensor buffer convention (for standard rear camera in ROTATION_90):
 * - Raw TOP-LEFT     = (s = 0, t = 0)
 * - Raw TOP-RIGHT    = (s = 1, t = 0)
 * - Raw BOTTOM-LEFT  = (s = 0, t = 1)
 * - Raw BOTTOM-RIGHT = (s = 1, t = 1)
 */
class CameraGlTransformTest {

    // AOSP GLConsumer: stMatrix = mtxFlipV * mtxRot90 -> (s = 1 - v, t = 1 - u)
    private val stMatrixHalRot90 = floatArrayOf(
        0f, -1f, 0f, 0f,
        -1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f,
        1f, 1f, 0f, 1f,
    )

    // AOSP GLConsumer for 270-degree mounted sensor -> (s = v, t = u)
    private val stMatrixHalRot270 = floatArrayOf(
        0f, 1f, 0f, 0f,
        1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f,
    )

    // Standard OpenGL vertical flip only (no HAL 90-deg rotation) -> (s = u, t = 1 - v)
    private val stMatrixFlipVOnly = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, -1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 1f, 0f, 1f,
    )

    private fun combinedMatrix(
        stMatrix: FloatArray,
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        dstHeight: Int,
        displayRotation: Int,
        sensorToDisplayRotationDeg: Int,
    ): FloatArray {
        val crop = FloatArray(16)
        CameraGlTransform.computeCropMatrix(
            stMatrix = stMatrix,
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            dstWidth = dstWidth,
            dstHeight = dstHeight,
            displayRotation = displayRotation,
            sensorToDisplayRotationDeg = sensorToDisplayRotationDeg,
            outCropMatrix = crop,
        )
        val combined = FloatArray(16)
        CameraGlTransform.multiply4x4(stMatrix, crop, combined)
        return combined
    }

    private fun assertCorner(
        matrix: FloatArray,
        quadU: Float,
        quadV: Float,
        expectedS: Float,
        expectedT: Float,
    ) {
        val (s, t) = CameraGlTransform.transformUv(matrix, quadU, quadV)
        assertEquals("s coord mismatch for ($quadU,$quadV)", expectedS, s, 1e-4f)
        assertEquals("t coord mismatch for ($quadU,$quadV)", expectedT, t, 1e-4f)
    }

    @Test
    fun halRot90_landscapeRotation90_maps16by9Upright() {
        val m = combinedMatrix(
            stMatrix = stMatrixHalRot90,
            srcWidth = 1280,
            srcHeight = 720,
            dstWidth = 1280,
            dstHeight = 720,
            displayRotation = Surface.ROTATION_90,
            sensorToDisplayRotationDeg = 0,
        )
        // Screen TOP-LEFT (0,1) -> raw TOP-LEFT (0,0)
        assertCorner(m, 0f, 1f, 0f, 0f)
        // Screen TOP-RIGHT (1,1) -> raw TOP-RIGHT (1,0)
        assertCorner(m, 1f, 1f, 1f, 0f)
        // Screen BOTTOM-LEFT (0,0) -> raw BOTTOM-LEFT (0,1)
        assertCorner(m, 0f, 0f, 0f, 1f)
        // Screen BOTTOM-RIGHT (1,0) -> raw BOTTOM-RIGHT (1,1)
        assertCorner(m, 1f, 0f, 1f, 1f)
    }

    @Test
    fun halRot90_landscapeRotation270_maps16by9UprightReverse() {
        val m = combinedMatrix(
            stMatrix = stMatrixHalRot90,
            srcWidth = 1920,
            srcHeight = 1080,
            dstWidth = 1920,
            dstHeight = 1080,
            displayRotation = Surface.ROTATION_270,
            sensorToDisplayRotationDeg = 180,
        )
        // Reverse landscape flips 180° relative to ROTATION_90 so output stays upright
        assertCorner(m, 0f, 1f, 1f, 1f)
        assertCorner(m, 1f, 1f, 0f, 1f)
        assertCorner(m, 0f, 0f, 1f, 0f)
        assertCorner(m, 1f, 0f, 0f, 0f)
    }

    @Test
    fun halRot270_landscapeRotation90_maps16by9Upright() {
        val m = combinedMatrix(
            stMatrix = stMatrixHalRot270,
            srcWidth = 1280,
            srcHeight = 720,
            dstWidth = 1280,
            dstHeight = 720,
            displayRotation = Surface.ROTATION_90,
            sensorToDisplayRotationDeg = 180,
        )
        // Sensor mounted at 270° in ROTATION_90 must map 180°-rotated relative to 90° sensor
        assertCorner(m, 0f, 1f, 1f, 1f)
        assertCorner(m, 1f, 1f, 0f, 1f)
        assertCorner(m, 0f, 0f, 1f, 0f)
        assertCorner(m, 1f, 0f, 0f, 0f)
    }

    @Test
    fun flipVOnly_landscapeRotation90_and_270_stayUpright() {
        val m90 = combinedMatrix(
            stMatrix = stMatrixFlipVOnly,
            srcWidth = 1280,
            srcHeight = 720,
            dstWidth = 1280,
            dstHeight = 720,
            displayRotation = Surface.ROTATION_90,
            sensorToDisplayRotationDeg = 0,
        )
        assertCorner(m90, 0f, 1f, 0f, 0f)
        assertCorner(m90, 1f, 1f, 1f, 0f)
        assertCorner(m90, 0f, 0f, 0f, 1f)
        assertCorner(m90, 1f, 0f, 1f, 1f)

        val m270 = combinedMatrix(
            stMatrix = stMatrixFlipVOnly,
            srcWidth = 1280,
            srcHeight = 720,
            dstWidth = 1280,
            dstHeight = 720,
            displayRotation = Surface.ROTATION_270,
            sensorToDisplayRotationDeg = 180,
        )
        assertCorner(m270, 0f, 1f, 1f, 1f)
        assertCorner(m270, 1f, 1f, 0f, 1f)
        assertCorner(m270, 0f, 0f, 1f, 0f)
        assertCorner(m270, 1f, 0f, 0f, 0f)
    }

    @Test
    fun halRot90_fourByThreeSource_centerCropsVerticallyWithoutStretch() {
        // 1440x1080 (4:3) camera buffer rendered into 1280x720 (16:9) encoder surface
        val m = combinedMatrix(
            stMatrix = stMatrixHalRot90,
            srcWidth = 1440,
            srcHeight = 1080,
            dstWidth = 1280,
            dstHeight = 720,
            displayRotation = Surface.ROTATION_90,
            sensorToDisplayRotationDeg = 0,
        )
        // Horizontal axis must span full [0.0, 1.0]; vertical axis must span centered [0.125, 0.875] (75% = exact 16:9)
        assertCorner(m, 0f, 1f, 0f, 0.125f)
        assertCorner(m, 1f, 1f, 1f, 0.125f)
        assertCorner(m, 0f, 0f, 0f, 0.875f)
        assertCorner(m, 1f, 0f, 1f, 0.875f)
    }

    @Test
    fun landscapeDisplayDegrees_safelyDefaultsNonLandscapeTo90() {
        assertEquals(90, CameraGlTransform.landscapeDisplayDegrees(Surface.ROTATION_0))
        assertEquals(90, CameraGlTransform.landscapeDisplayDegrees(Surface.ROTATION_90))
        assertEquals(90, CameraGlTransform.landscapeDisplayDegrees(Surface.ROTATION_180))
        assertEquals(270, CameraGlTransform.landscapeDisplayDegrees(Surface.ROTATION_270))
    }
}
