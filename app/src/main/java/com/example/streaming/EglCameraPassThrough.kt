package com.example.streaming

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Lightweight zero-overlay OpenGL ES 2.0 camera pass-through for [LocalPreviewReplayRecorder].
 * Uses the exact same [CameraGlTransform] math as [EglOverlayCompositor] so preview goal replays
 * are ALWAYS upright horizontal 16:9 with zero vertical distortion across all Android Camera2 HALs.
 */
class EglCameraPassThrough(
    private val encoderSurface: Surface,
    private val width: Int,
    private val height: Int,
) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var program = 0
    private var cameraTexId = 0
    private var stMatrixHandle = 0
    private var cropMatrixHandle = 0
    private var posHandle = 0
    private var texHandle = 0
    private var camSamplerHandle = 0

    private val stMatrix = FloatArray(16)
    private val cropMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    @Volatile private var cameraSrcWidth: Int = width
    @Volatile private var cameraSrcHeight: Int = height
    @Volatile private var cameraRotationDegrees: Int = 0
    @Volatile private var currentDisplayRotation: Int = Surface.ROTATION_90

    var cameraSurfaceTexture: SurfaceTexture? = null
        private set
    var cameraInputSurface: Surface? = null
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

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        cameraTexId = textures[0]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glViewport(0, 0, width, height)
        GLES20.glUseProgram(program)
        GLES20.glUniform1i(camSamplerHandle, 0)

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
    }

    fun setCameraInputConfig(srcWidth: Int, srcHeight: Int, rotationDegrees: Int) {
        if (srcWidth > 0 && srcHeight > 0) {
            cameraSrcWidth = srcWidth
            cameraSrcHeight = srcHeight
        }
        cameraRotationDegrees = ((rotationDegrees % 360) + 360) % 360
    }

    fun setDisplayRotation(surfaceRotation: Int) {
        if (surfaceRotation == Surface.ROTATION_90 || surfaceRotation == Surface.ROTATION_270) {
            currentDisplayRotation = surfaceRotation
        }
    }

    fun updateCameraBufferSize(bufWidth: Int, bufHeight: Int) {
        if (bufWidth > 0 && bufHeight > 0) {
            cameraSrcWidth = bufWidth
            cameraSrcHeight = bufHeight
            runCatching { cameraSurfaceTexture?.setDefaultBufferSize(bufWidth, bufHeight) }
        }
    }

    fun drawFrame(presentationTimeNs: Long) {
        val st = cameraSurfaceTexture ?: return
        st.updateTexImage()
        st.getTransformMatrix(stMatrix)

        CameraGlTransform.computeCropMatrix(
            stMatrix = stMatrix,
            srcWidth = cameraSrcWidth,
            srcHeight = cameraSrcHeight,
            dstWidth = width,
            dstHeight = height,
            displayRotation = currentDisplayRotation,
            sensorToDisplayRotationDeg = cameraRotationDegrees,
            outCropMatrix = cropMatrix,
        )

        GLES20.glUniformMatrix4fv(stMatrixHandle, 1, false, stMatrix, 0)
        GLES20.glUniformMatrix4fv(cropMatrixHandle, 1, false, cropMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, presentationTimeNs)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    fun release() {
        runCatching { cameraInputSurface?.release() }
        runCatching { cameraSurfaceTexture?.release() }
        cameraInputSurface = null
        cameraSurfaceTexture = null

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
            void main() {
                gl_Position = aPosition;
                vec4 cropped = uCropMatrix * vec4(aTexCoord, 0.0, 1.0);
                vCameraCoord = (uSTMatrix * cropped).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision highp float;
            uniform samplerExternalOES uCameraTex;
            varying vec2 vCameraCoord;
            void main() {
                gl_FragColor = vec4(texture2D(uCameraTex, vCameraCoord).rgb, 1.0);
            }
        """
    }
}
