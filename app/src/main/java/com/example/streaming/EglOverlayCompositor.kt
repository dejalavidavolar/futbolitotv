package com.example.streaming

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs

/**
 * Hardware-accelerated OpenGL ES 2.0 compositor that blends either the live CameraX OES texture
 * or the instant-replay MediaPlayer OES texture with the HD ARGB broadcast overlay bitmap directly
 * into the MediaCodec H.264 horizontal 16:9 input Surface.
 *
 * Key quality & reliability guarantees:
 * - Exact Porter-Duff SRC_OVER premultiplied-alpha compositing (`ovl.rgb + cam.rgb * (1.0 - ovl.a)`),
 *   eliminating dark halos around HD text and keeping translucent whites (ESPN, Starball) vivid and bright.
 * - Guaranteed horizontal 16:9 framing via UV rotation & aspect-ratio center-crop matrix (`uCropMatrix`),
 *   preventing portrait distortion or upside-down flips regardless of device sensor orientation.
 * - Zero-allocation per-frame rendering with in-place GLUtils.texSubImage2D() updates.
 */
class EglOverlayCompositor(
    private val encoderSurface: Surface,
    private val width: Int,
    private val height: Int,
) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var program = 0
    private var cameraTexId = 0
    private var replayTexId = 0
    private var overlayTexId = 0
    private var stMatrixHandle = 0
    private var cropMatrixHandle = 0
    private var posHandle = 0
    private var texHandle = 0
    private var camSamplerHandle = 0
    private var ovlSamplerHandle = 0

    private val stMatrix = FloatArray(16)
    private val cameraCropMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val replayCropMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val workingCropMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    @Volatile private var cameraSrcWidth: Int = width
    @Volatile private var cameraSrcHeight: Int = height
    @Volatile private var cameraRotationDegrees: Int = 0
    @Volatile private var cameraCropDirty: Boolean = true

    private var lastOverlayVersion = -1L
    private var overlayTextureAllocated = false

    var cameraSurfaceTexture: SurfaceTexture? = null
        private set
    var cameraInputSurface: Surface? = null
        private set

    var replaySurfaceTexture: SurfaceTexture? = null
        private set
    var replayInputSurface: Surface? = null
        private set

    private val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(QUAD_VERTICES)
        .apply { position(0) }

    fun init() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "No se pudo inicializar EGL" }

        val attribList = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)) {
            "No se encontró configuración EGL compatible"
        }
        val config = configs[0] ?: error("EGLConfig nulo")

        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        eglSurface = EGL14.eglCreateWindowSurface(
            eglDisplay,
            config,
            encoderSurface,
            intArrayOf(EGL14.EGL_NONE),
            0,
        )
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            "No se pudo activar el contexto EGL"
        }

        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        posHandle = GLES20.glGetAttribLocation(program, "aPosition")
        texHandle = GLES20.glGetAttribLocation(program, "aTexCoord")
        stMatrixHandle = GLES20.glGetUniformLocation(program, "uSTMatrix")
        cropMatrixHandle = GLES20.glGetUniformLocation(program, "uCropMatrix")
        camSamplerHandle = GLES20.glGetUniformLocation(program, "uCameraTex")
        ovlSamplerHandle = GLES20.glGetUniformLocation(program, "uOverlayTex")

        val textures = IntArray(3)
        GLES20.glGenTextures(3, textures, 0)
        cameraTexId = textures[0]
        replayTexId = textures[1]
        overlayTexId = textures[2]

        configureOesTexture(cameraTexId)
        configureOesTexture(replayTexId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        // Configure constant GL state once instead of every frame
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glViewport(0, 0, width, height)
        GLES20.glUseProgram(program)
        GLES20.glUniform1i(camSamplerHandle, 0)
        GLES20.glUniform1i(ovlSamplerHandle, 1)

        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

        vertexBuffer.position(2)
        GLES20.glEnableVertexAttribArray(texHandle)
        GLES20.glVertexAttribPointer(texHandle, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

        cameraSurfaceTexture = SurfaceTexture(cameraTexId).apply {
            setDefaultBufferSize(width, height)
        }
        cameraInputSurface = Surface(cameraSurfaceTexture)

        replaySurfaceTexture = SurfaceTexture(replayTexId).apply {
            setDefaultBufferSize(width, height)
        }
        replayInputSurface = Surface(replaySurfaceTexture)
    }

    /**
     * Updates camera source dimensions and rotation degrees from CameraX SurfaceRequest /
     * TransformationInfo so the encoded output is ALWAYS upright horizontal 16:9 with center-crop.
     */
    fun setCameraInputConfig(srcWidth: Int, srcHeight: Int, rotationDegrees: Int) {
        if (srcWidth > 0 && srcHeight > 0) {
            cameraSrcWidth = srcWidth
            cameraSrcHeight = srcHeight
        }
        cameraRotationDegrees = ((rotationDegrees % 360) + 360) % 360
        cameraCropDirty = true
    }

    fun updateCameraBufferSize(bufWidth: Int, bufHeight: Int) {
        if (bufWidth > 0 && bufHeight > 0) {
            cameraSrcWidth = bufWidth
            cameraSrcHeight = bufHeight
            cameraCropDirty = true
            runCatching { cameraSurfaceTexture?.setDefaultBufferSize(bufWidth, bufHeight) }
        }
    }

    private fun configureOesTexture(texId: Int) {
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    fun drawFrame(overlayBitmap: Bitmap, overlayVersion: Long, presentationTimeNs: Long) {
        val st = cameraSurfaceTexture ?: return
        st.updateTexImage()
        st.getTransformMatrix(stMatrix)

        // Check whether SurfaceTexture's own stMatrix already rotated the texture 90/270 degrees
        val stHas90Deg = abs(stMatrix[0]) < 0.5f && abs(stMatrix[1]) > 0.5f
        val effectiveRot = if (stHas90Deg) {
            // HAL already applied 90-degree sensor rotation in stMatrix; only apply 180 flip if upside-down
            if (cameraRotationDegrees == 180) 180 else 0
        } else {
            cameraRotationDegrees
        }

        buildCenterCropUvMatrix(
            outMatrix = cameraCropMatrix,
            srcW = cameraSrcWidth,
            srcH = cameraSrcHeight,
            dstW = width,
            dstH = height,
            rotationDeg = effectiveRot,
        )
        cameraCropDirty = false

        renderQuad(cameraTexId, cameraCropMatrix, overlayBitmap, overlayVersion, presentationTimeNs)
    }

    fun drawReplayFrame(overlayBitmap: Bitmap, overlayVersion: Long, presentationTimeNs: Long) {
        val st = replaySurfaceTexture ?: return
        st.updateTexImage()
        st.getTransformMatrix(stMatrix)
        // Replay MP4 is already encoded by our horizontal 16:9 encoder; always use clean identity crop
        Matrix.setIdentityM(replayCropMatrix, 0)
        renderQuad(replayTexId, replayCropMatrix, overlayBitmap, overlayVersion, presentationTimeNs)
    }

    /**
     * Builds a UV transform matrix that maps horizontal destination coordinates [0..1] to
     * upright, center-cropped source texture coordinates [0..1], guaranteeing zero vertical stretching.
     */
    private fun buildCenterCropUvMatrix(
        outMatrix: FloatArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
        rotationDeg: Int,
    ) {
        val isQuarterTurn = rotationDeg == 90 || rotationDeg == 270
        val orientedSrcW = if (isQuarterTurn) srcH else srcW
        val orientedSrcH = if (isQuarterTurn) srcW else srcH

        val srcAspect = orientedSrcW.toFloat() / orientedSrcH.toFloat().coerceAtLeast(1f)
        val dstAspect = dstW.toFloat() / dstH.toFloat().coerceAtLeast(1f)

        var scaleX = 1f
        var scaleY = 1f
        if (srcAspect > dstAspect * 1.005f) {
            // Source is wider than 16:9 -> crop left & right cleanly
            scaleX = dstAspect / srcAspect
        } else if (srcAspect < dstAspect * 0.995f) {
            // Source is taller than 16:9 -> crop top & bottom cleanly
            scaleY = srcAspect / dstAspect
        }

        Matrix.setIdentityM(workingCropMatrix, 0)
        Matrix.translateM(workingCropMatrix, 0, 0.5f, 0.5f, 0f)
        if (rotationDeg != 0) {
            Matrix.rotateM(workingCropMatrix, 0, rotationDeg.toFloat(), 0f, 0f, 1f)
        }
        Matrix.scaleM(workingCropMatrix, 0, scaleX, scaleY, 1f)
        Matrix.translateM(workingCropMatrix, 0, -0.5f, -0.5f, 0f)
        System.arraycopy(workingCropMatrix, 0, outMatrix, 0, 16)
    }

    private fun renderQuad(
        oesTexId: Int,
        cropMatrix: FloatArray,
        overlayBitmap: Bitmap,
        overlayVersion: Long,
        presentationTimeNs: Long,
    ) {
        if (overlayVersion != lastOverlayVersion && !overlayBitmap.isRecycled) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexId)
            if (!overlayTextureAllocated) {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, overlayBitmap, 0)
                overlayTextureAllocated = true
            } else {
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, overlayBitmap)
            }
            lastOverlayVersion = overlayVersion
        }

        GLES20.glUniformMatrix4fv(stMatrixHandle, 1, false, stMatrix, 0)
        GLES20.glUniformMatrix4fv(cropMatrixHandle, 1, false, cropMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, presentationTimeNs)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    fun release() {
        runCatching { cameraInputSurface?.release() }
        runCatching { cameraSurfaceTexture?.release() }
        runCatching { replayInputSurface?.release() }
        runCatching { replaySurfaceTexture?.release() }
        cameraInputSurface = null
        cameraSurfaceTexture = null
        replayInputSurface = null
        replaySurfaceTexture = null
        overlayTextureAllocated = false

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }

    private fun createProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSource)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private val QUAD_VERTICES = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f,
        )

        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uSTMatrix;
            uniform mat4 uCropMatrix;
            varying vec2 vCameraCoord;
            varying vec2 vOverlayCoord;
            void main() {
                gl_Position = aPosition;
                vec4 cropped = uCropMatrix * vec4(aTexCoord, 0.0, 1.0);
                vCameraCoord = (uSTMatrix * cropped).xy;
                vOverlayCoord = vec2(aTexCoord.x, 1.0 - aTexCoord.y);
            }
        """

        // Exact Porter-Duff SRC_OVER for Android ARGB_8888 premultiplied-alpha bitmaps:
        // eliminates gray dimming on ESPN watermark and dark anti-aliasing halos on HD scoreboard text.
        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision highp float;
            uniform samplerExternalOES uCameraTex;
            uniform sampler2D uOverlayTex;
            varying vec2 vCameraCoord;
            varying vec2 vOverlayCoord;
            void main() {
                vec4 cam = texture2D(uCameraTex, vCameraCoord);
                vec4 ovl = texture2D(uOverlayTex, vOverlayCoord);
                vec3 composed = clamp(ovl.rgb + cam.rgb * (1.0 - ovl.a), 0.0, 1.0);
                gl_FragColor = vec4(composed, 1.0);
            }
        """
    }
}
