package app.alphareimagined.data

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pinta imágenes en la superficie de un codificador de vídeo, cada una con su hora. Va con su propio contexto gráfico: así
 * no compite con la pantalla. Todo tiene que llamarse desde el mismo hilo.
 */
internal class Painter(to: Surface, private val width: Int, private val height: Int) {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val context: EGLContext
    private val surface: EGLSurface
    private val program: Int
    private val texture = IntArray(1)
    private var size = 0 to 0
    private fun quad(vararg v: Float) = ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(v).apply { rewind() }
    private val corners = quad(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val plain = quad(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
    private val mirrored = quad(1f, 1f, 0f, 1f, 1f, 0f, 0f, 0f)

    init {
        EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
        val found = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        // 0x3142: que la superficie se pueda grabar.
        val want = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1, EGL14.EGL_NONE)
        if (!EGL14.eglChooseConfig(display, want, 0, found, 0, 1, n, 0) || n[0] == 0) throw IOException("no graphics configuration for recording")
        context = EGL14.eglCreateContext(display, found[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        surface = EGL14.eglCreateWindowSurface(display, found[0], to, intArrayOf(EGL14.EGL_NONE), 0)
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) throw IOException("graphics error ${EGL14.eglGetError()}")
        fun shader(type: Int, code: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, code); GLES20.glCompileShader(it) }
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, "attribute vec4 p; attribute vec2 t; varying vec2 v; void main() { gl_Position = p; v = t; }"))
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, "precision mediump float; varying vec2 v; uniform sampler2D s; void main() { gl_FragColor = texture2D(s, v); }"))
        GLES20.glLinkProgram(program)
        GLES20.glUseProgram(program)
        GLES20.glGenTextures(1, texture, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0])
        for ((k, v) in listOf(GLES20.GL_TEXTURE_MIN_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_MAG_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_WRAP_S to GLES20.GL_CLAMP_TO_EDGE, GLES20.GL_TEXTURE_WRAP_T to GLES20.GL_CLAMP_TO_EDGE)) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, v)
    }

    fun paint(b: Bitmap, mirror: Boolean, atNanos: Long) {
        GLES20.glViewport(0, 0, width, height)
        if (size == b.width to b.height) GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, b)
        else { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0); size = b.width to b.height }
        for ((name, data) in listOf("p" to corners, "t" to if (mirror) mirrored else plain)) {
            val at = GLES20.glGetAttribLocation(program, name)
            GLES20.glEnableVertexAttribArray(at); GLES20.glVertexAttribPointer(at, 2, GLES20.GL_FLOAT, false, 0, data)
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGLExt.eglPresentationTimeANDROID(display, surface, atNanos)
        if (!EGL14.eglSwapBuffers(display, surface)) throw IOException("graphics error ${EGL14.eglGetError()}")
    }

    fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, context); EGL14.eglReleaseThread()
    }
}
