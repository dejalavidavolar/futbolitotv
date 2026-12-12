package com.example.streaming

import android.view.Surface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure, zero-allocation OpenGL ES 4x4 texture-coordinate transform solver that guarantees
 * upright, undistorted horizontal 16:9 camera framing across all Android Camera2/CameraX drivers.
 *
 * Why this exists:
 * On Android phones (natural orientation = portrait), Camera2 HAL (`Camera3OutputStream`) attaches
 * `NATIVE_WINDOW_TRANSFORM_ROT_90` (or `ROT_270`) to `SurfaceTexture`, so `getTransformMatrix()`
 * already rotates the landscape sensor buffer into PORTRAIT (`ROTATION_0`) space.
 * When rendering onto a landscape 16:9 encoder surface (`1280x720` / `1920x1080`):
 * - If `stMatrix` includes a 90/270-degree rotation (`stHas90Deg == true`), we must compensate for
 *   the current landscape display rotation (`-90°` for `ROTATION_90`, `+90°` for `ROTATION_270`) so
 *   `stMatrix * cropMatrix` maps the landscape quad 1:1 to upright horizontal sensor coordinates.
 * - If `stMatrix` does NOT include a 90-degree rotation (e.g., natural-landscape tablets or drivers
 *   delivering raw sensor orientation), we rotate by `-sensorToDisplayRotationDeg` (`0°` or `180°`).
 * - Aspect-ratio center-cropping is computed from the TRUE post-rotation orientation of
 *   `stMatrix * R_z(rot)` so `4:3` or mismatched camera buffers are cropped cleanly with zero stretch.
 */
object CameraGlTransform {

    /**
     * Converts an Android [Surface] rotation constant (`ROTATION_90` / `ROTATION_270`) into degrees.
     * Any non-landscape value safely falls back to `90` (`ROTATION_90`, standard landscape).
     */
    fun landscapeDisplayDegrees(surfaceRotation: Int): Int = when (surfaceRotation) {
        Surface.ROTATION_270 -> 270
        else -> 90
    }

    /**
     * Computes the 4x4 column-major [outCropMatrix] such that `stMatrix * outCropMatrix * uv`
     * samples upright, center-cropped horizontal 16:9 camera pixels for the given destination size.
     */
    fun computeCropMatrix(
        stMatrix: FloatArray,
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        dstHeight: Int,
        displayRotation: Int,
        sensorToDisplayRotationDeg: Int,
        outCropMatrix: FloatArray,
    ) {
        val stHas90Deg = abs(stMatrix[0]) < 0.5f && abs(stMatrix[1]) > 0.5f

        val displayDeg = landscapeDisplayDegrees(displayRotation)
        val normSensorDeg = ((sensorToDisplayRotationDeg % 360) + 360) % 360

        // Rotation angle (CCW in UV space) applied before stMatrix:
        // - When stMatrix already rotated raw sensor -> portrait (ROTATION_0), apply -displayDeg
        //   so ROTATION_90 -> -90° (+270°) and ROTATION_270 -> -270° (+90°).
        // - When stMatrix did NOT rotate raw sensor -> portrait, apply -normSensorDeg (0° or 180°).
        val uvRotDeg = if (stHas90Deg) {
            (360 - displayDeg) % 360
        } else {
            (360 - normSensorDeg) % 360
        }

        // Determine the true post-rotation mapping of screen +X into raw buffer (s, t)
        // by multiplying the upper-left 2x2 of stMatrix with R_z(uvRotDeg).
        val rad = Math.toRadians(uvRotDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()

        // Column 0 of (stMatrix * R_z(uvRotDeg)) = stMatrix * (c, s)
        val totalCol0X = stMatrix[0] * c + stMatrix[4] * s
        val totalCol0Y = stMatrix[1] * c + stMatrix[5] * s

        val safeSrcW = srcWidth.coerceAtLeast(1)
        val safeSrcH = srcHeight.coerceAtLeast(1)
        val swapsRawAxes = abs(totalCol0X) < abs(totalCol0Y)
        val effectiveSrcW = if (swapsRawAxes) safeSrcH else safeSrcW
        val effectiveSrcH = if (swapsRawAxes) safeSrcW else safeSrcH

        val srcAspect = effectiveSrcW.toFloat() / effectiveSrcH.toFloat()
        val dstAspect = dstWidth.coerceAtLeast(1).toFloat() / dstHeight.coerceAtLeast(1).toFloat()

        var scaleX = 1f
        var scaleY = 1f
        if (srcAspect > dstAspect * 1.005f) {
            // Source is wider than destination -> crop left & right cleanly
            scaleX = dstAspect / srcAspect
        } else if (srcAspect < dstAspect * 0.995f) {
            // Source is taller than destination -> crop top & bottom cleanly
            scaleY = srcAspect / dstAspect
        }

        // Build M = T(+0.5, +0.5) * R_z(uvRotDeg) * S(scaleX, scaleY) * T(-0.5, -0.5)
        // in OpenGL column-major order directly (zero Android android.opengl.Matrix dependency so
        // pure JVM unit tests can verify every single corner!).
        val m00 = c * scaleX
        val m10 = s * scaleX
        val m01 = -s * scaleY
        val m11 = c * scaleY
        val tx = 0.5f - 0.5f * (m00 + m01)
        val ty = 0.5f - 0.5f * (m10 + m11)

        outCropMatrix[0] = m00
        outCropMatrix[1] = m10
        outCropMatrix[2] = 0f
        outCropMatrix[3] = 0f

        outCropMatrix[4] = m01
        outCropMatrix[5] = m11
        outCropMatrix[6] = 0f
        outCropMatrix[7] = 0f

        outCropMatrix[8] = 0f
        outCropMatrix[9] = 0f
        outCropMatrix[10] = 1f
        outCropMatrix[11] = 0f

        outCropMatrix[12] = tx
        outCropMatrix[13] = ty
        outCropMatrix[14] = 0f
        outCropMatrix[15] = 1f
    }

    /**
     * Pure JVM 4x4 column-major matrix multiply `out = a * b`, used for verification & testing.
     */
    fun multiply4x4(a: FloatArray, b: FloatArray, out: FloatArray) {
        for (col in 0 until 4) {
            for (row in 0 until 4) {
                var sum = 0f
                for (k in 0 until 4) {
                    sum += a[k * 4 + row] * b[col * 4 + k]
                }
                out[col * 4 + row] = sum
            }
        }
    }

    /**
     * Transforms a 2D texture coordinate `(u, v)` by column-major 4x4 matrix `m`.
     */
    fun transformUv(m: FloatArray, u: Float, v: Float): Pair<Float, Float> {
        val x = m[0] * u + m[4] * v + m[12]
        val y = m[1] * u + m[5] * v + m[13]
        return x to y
    }
}
