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
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * High-efficiency hardware-accelerated OpenGL ES 2.0 compositor that blends either the live
 * CameraX OES texture or the instant-replay MediaPlayer OES texture with the dirty-cached ARGB
 * scoreboard/replay overlay directly into the MediaCodec H.264 input Surface.
 *
 * Battery & GPU optimizations:
 * - Static GL program, viewport, vertex attributes & sampler bindings configured once in init()
 * - No redundant glClear() on tile-based mobile GPUs (fullscreen opaque quad covers 100% of pixels)
 * - In-place GLUtils.texSubImage2D() updates after initial allocation (zero GPU texture reallocation)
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
    private var posHandle = 0
    private var texHandle = 0
    private var camSamplerHandle = 0
    private var ovlSamplerHandle = 0

    private val stMatrix = FloatArray(16)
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

    private fun configureOesTexture(texId: Int) {
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    fun drawFrame(overlayBitmap: Bitmap, overlayVersion: Long, presentationTimeNs: Long) {
        val st = cameraSurfaceTexture ?: return
        drawFromSurfaceTexture(st, cameraTexId, overlayBitmap, overlayVersion, presentationTimeNs)
    }

    fun drawReplayFrame(overlayBitmap: Bitmap, overlayVersion: Long, presentationTimeNs: Long) {
        val st = replaySurfaceTexture ?: return
        drawFromSurfaceTexture(st, replayTexId, overlayBitmap, overlayVersion, presentationTimeNs)
    }

    private fun drawFromSurfaceTexture(
        st: SurfaceTexture,
        oesTexId: Int,
        overlayBitmap: Bitmap,
        overlayVersion: Long,
        presentationTimeNs: Long,
    ) {
        st.updateTexImage()
        st.getTransformMatrix(stMatrix)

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
            varying vec2 vCameraCoord;
            varying vec2 vOverlayCoord;
            void main() {
                gl_Position = aPosition;
                vCameraCoord = (uSTMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
                vOverlayCoord = vec2(aTexCoord.x, 1.0 - aTexCoord.y);
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uCameraTex;
            uniform sampler2D uOverlayTex;
            varying vec2 vCameraCoord;
            varying vec2 vOverlayCoord;
            void main() {
                vec4 cam = texture2D(uCameraTex, vCameraCoord);
                vec4 ovl = texture2D(uOverlayTex, vOverlayCoord);
                gl_FragColor = vec4(mix(cam.rgb, ovl.rgb, ovl.a), 1.0);
            }
        """
    }
}
