package app.alphareimagined.film

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30.*
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import app.alphareimagined.core.Cube
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Tone
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Cómo viene el color en el vídeo: [full] si usa los valores enteros o solo el tramo legal, [wide] si son los colores de BT.2020,
 * [deep] si trae 10 bits. [stretched], si la gráfica no ha hecho caso de [full] y la ha estirado como si solo usara el tramo legal. En una
 * copia ligera, [origin] es cómo venía en el vídeo del que salió.
 */
data class Signal(val full: Boolean = false, val wide: Boolean = false, val deep: Boolean = false, val stretched: Boolean = false, val origin: Signal? = null) {
    /**
     * Las curvas de Sony cuentan sobre los 1023 valores. Si la cámara solo usó el tramo legal, quien lee el vídeo lo ha estirado,
     * y hay que volver a la escala de la curva: por cuánto se multiplica y cuánto se suma.
     */
    fun scale(g: Gamma?): Pair<Float, Float> {
        val s = origin ?: this
        return if (g == null) 1f to 0f else if (s.stretched || !s.full && (g == Gamma.SLOG2 || g == Gamma.SLOG3 || g == Gamma.SLOG3_CINE)) 876f / 1023f to 64f / 1023f else 1f to 0f
    }
}

/** Cómo se revela: la curva del vídeo, cuánta luz se le suma, el LUT y con qué fuerza. Sin [gamma], la imagen sale como se grabó. */
class Recipe(val gamma: Gamma?, val stops: Float = 0f, val look: Cube? = null, val strength: Float = 1f)

/**
 * La ampliadora: recibe los fotogramas del vídeo en [input] y los pinta revelados donde se le diga. Tiene su propio contexto
 * gráfico y todo tiene que llamarse desde el mismo hilo.
 */
class Enlarger(private val grain: Boolean = true) : Closeable {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: EGLContext
    private val idle: EGLSurface
    private var out: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program: Int
    /** El camino corriente, en el que la gráfica convierte el color por su cuenta. */
    private val plain: Int
    /** Si la gráfica entrega el vídeo sin convertir. */
    var bare: Boolean; private set
    private val film = IntArray(1)
    private val lut = IntArray(1)
    private var loaded: Cube? = null
    /** Cuántas capas van en cada fila de la lámina, y lo que mide entera. */
    private var sheet = FloatArray(3)
    private val texture: SurfaceTexture
    private val bell = HandlerThread("film-bell").apply { start() }
    private val ready = Semaphore(0)
    val input: Surface
    private val turn = FloatArray(16)
    private val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)).apply { rewind() }
    private var hand: (() -> Unit)? = null

    init {
        EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
        val found = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        // 0x40: OpenGL ES 3. 0x3142: que lo pintado se pueda grabar.
        val want = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, 0x3142, 1, EGL14.EGL_NONE)
        if (!EGL14.eglChooseConfig(display, want, 0, found, 0, 1, n, 0) || n[0] == 0) throw IOException("no graphics configuration")
        config = found[0]!!
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        idle = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        if (!EGL14.eglMakeCurrent(display, idle, idle, context)) throw IOException("graphics error ${EGL14.eglGetError()}")
        val can = glGetString(GL_EXTENSIONS).orEmpty().split(' ').contains("GL_EXT_YUV_target")
        val best = if (can && trusted) runCatching { link(true) }.getOrNull() else null
        bare = best != null
        plain = link(false)
        program = best ?: plain
        glGenTextures(1, film, 0); glGenTextures(1, lut, 0)
        glActiveTexture(GL_TEXTURE0); glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, film[0])
        for ((k, v) in listOf(GL_TEXTURE_MIN_FILTER to GL_LINEAR, GL_TEXTURE_MAG_FILTER to GL_LINEAR, GL_TEXTURE_WRAP_S to GL_CLAMP_TO_EDGE, GL_TEXTURE_WRAP_T to GL_CLAMP_TO_EDGE)) glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, v)
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, lut[0])
        for ((k, v) in listOf(GL_TEXTURE_MIN_FILTER to GL_LINEAR, GL_TEXTURE_MAG_FILTER to GL_LINEAR, GL_TEXTURE_WRAP_S to GL_CLAMP_TO_EDGE, GL_TEXTURE_WRAP_T to GL_CLAMP_TO_EDGE)) glTexParameteri(GL_TEXTURE_2D, k, v)
        // Una rejilla cualquiera: sin ella, algunas gráficas no pintan nada aunque no se use.
        load(Cube(2, ShortArray(24), Gamma.PLAIN)); loaded = null
        for (p in setOf(program, plain)) { glUseProgram(p); glUniform1i(glGetUniformLocation(p, "film"), 0); glUniform1i(glGetUniformLocation(p, "lut"), 1) }
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, corners)
        texture = SurfaceTexture(film[0])
        texture.setOnFrameAvailableListener({ hand?.invoke() ?: ready.release() }, Handler(bell.looper))
        input = Surface(texture)
    }

    private fun at(n: String) = glGetUniformLocation(program, n)

    private fun link(bare: Boolean): Int {
        fun shader(type: Int, code: String): Int {
            val s = glCreateShader(type); glShaderSource(s, code); glCompileShader(s)
            val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) { val why = glGetShaderInfoLog(s); glDeleteShader(s); throw IOException("shader: $why") }
            return s
        }
        val p = glCreateProgram(); val v = shader(GL_VERTEX_SHADER, Shades.VERTEX); val f = shader(GL_FRAGMENT_SHADER, Shades.fragment(bare))
        glAttachShader(p, v); glAttachShader(p, f); glBindAttribLocation(p, 0, "p"); glLinkProgram(p); glDeleteShader(v); glDeleteShader(f)
        val ok = IntArray(1); glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) { val why = glGetProgramInfoLog(p); glDeleteProgram(p); throw IOException("program: $why") }
        return p
    }

    /** Avisa en cuanto llega un fotograma, en vez de esperarlo con [await]. */
    fun onFrame(f: () -> Unit) { hand = f }

    fun size(w: Int, h: Int) = texture.setDefaultBufferSize(w, h)

    /** Espera al fotograma que se acaba de soltar y lo pone en la ampliadora. */
    fun await(ms: Long = 4000): Boolean { if (!ready.tryAcquire(ms, TimeUnit.MILLISECONDS)) return false; take(); return true }

    fun take() {
        // El fotograma se engancha en la ranura activa, y tiene que ser la suya.
        glActiveTexture(GL_TEXTURE0); texture.updateTexImage(); texture.getTransformMatrix(turn)
    }

    /** Dónde se pinta a partir de ahora. null, en ningún sitio. */
    fun aim(s: Surface?) {
        EGL14.eglMakeCurrent(display, idle, idle, context)
        if (out != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, out)
        out = if (s == null) EGL14.EGL_NO_SURFACE else EGL14.eglCreateWindowSurface(display, config, s, intArrayOf(EGL14.EGL_NONE), 0)
        if (out != EGL14.EGL_NO_SURFACE && !EGL14.eglMakeCurrent(display, out, out, context)) throw IOException("graphics error ${EGL14.eglGetError()}")
    }
    val aimed get() = out != EGL14.EGL_NO_SURFACE

    private fun load(c: Cube) {
        if (loaded === c) return
        val n = c.side; val cols = kotlin.math.ceil(kotlin.math.sqrt(n.toFloat())).toInt(); val rows = (n + cols - 1) / cols; val wide = cols * n; val tall = rows * n
        val b = ByteBuffer.allocateDirect(wide * tall * 16).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (y in 0 until tall) for (x in 0 until wide) {
            val z = y / n * cols + x / n; val o = if (z < n) ((z * n + y % n) * n + x % n) * 3 else -1
            for (k in 0..2) b.put(if (o < 0) 0f else (c.data[o + k].toInt() and 0xFFFF) / 65535f); b.put(1f)
        }
        b.rewind()
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, lut[0])
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, wide, tall, 0, GL_RGBA, GL_FLOAT, b)
        sheet = floatArrayOf(cols.toFloat(), wide.toFloat(), tall.toFloat())
        loaded = c
    }

    /** Pinta el fotograma que hay puesto. A la izquierda de [edge], de 0 a 1, se deja como se grabó. */
    fun draw(r: Recipe, s: Signal, x: Int, y: Int, w: Int, h: Int, edge: Float = 0f) {
        glUseProgram(program); glViewport(x, y, w, h)
        glActiveTexture(GL_TEXTURE0); glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, film[0]); glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, lut[0])
        glUniformMatrix4fv(at("turn"), 1, false, turn, 0)
        if (bare) {
            // De YCbCr a RGB, con los números de BT.709 o de BT.2020 y el tramo que use la señal.
            val (kr, kb) = if (s.wide) .2627f to .0593f else .2126f to .0722f; val kg = 1 - kr - kb
            val top = if (s.deep) 1023f else 255f; val unit = if (s.deep) 4f else 1f
            val ly = if (s.full) 1f else top / (219f * unit); val lc = if (s.full) 1f else top / (224f * unit)
            val rv = 2 * (1 - kr) * lc; val bu = 2 * (1 - kb) * lc
            glUniformMatrix3fv(at("yuv"), 1, false, floatArrayOf(ly, ly, ly, 0f, -bu * kb / kg, bu, rv, -rv * kr / kg, 0f), 0)
            glUniform3f(at("black"), if (s.full) 0f else 16f * unit / top, 128f * unit / top, 128f * unit / top)
        }
        val g = r.gamma
        s.scale(g).let { (k, b) -> glUniform2f(at("label"), k, b) }
        fun kind(g: Gamma?) = when (g) { null -> 0; Gamma.SLOG2 -> 1; Gamma.SLOG3, Gamma.SLOG3_CINE -> 2; Gamma.HLG -> 3; Gamma.PLAIN -> 4 }
        glUniform1i(at("curve"), kind(g))
        if (g != null) glUniformMatrix3fv(at("home"), 1, true, Tone.home.getValue(g), 0)
        glUniform1f(at("gain"), Math.pow(2.0, r.stops.toDouble()).toFloat())
        val c = r.look
        glUniform1f(at("strength"), if (c == null) 0f else r.strength)
        if (c != null) { load(c); glUniform1f(at("side"), c.side.toFloat()); glUniform3f(at("sheet"), sheet[0], sheet[1], sheet[2]); glUniform1i(at("diet"), kind(c.takes)); glUniformMatrix3fv(at("away"), 1, true, Tone.away.getValue(c.takes), 0) }
        glUniform1f(at("edge"), edge); glUniform1f(at("grain"), if (grain) 1f / 255f else 0f)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    fun clear() { glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT) }

    /** Entrega lo pintado. Al grabar, con la hora que le toca. */
    fun show(atNanos: Long = -1) {
        if (atNanos >= 0) EGLExt.eglPresentationTimeANDROID(display, out, atNanos)
        if (!EGL14.eglSwapBuffers(display, out)) throw IOException("graphics error ${EGL14.eglGetError()}")
    }

    /** Lo que habría pintado, en puntos de color y de arriba abajo. */
    fun grab(r: Recipe, s: Signal, w: Int, h: Int): IntArray {
        val tex = IntArray(1); val fb = IntArray(1)
        glGenTextures(1, tex, 0); glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, tex[0]); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        glGenFramebuffers(1, fb, 0); glBindFramebuffer(GL_FRAMEBUFFER, fb[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex[0], 0)
        try {
            draw(r, s, 0, 0, w, h)
            val b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()); glPixelStorei(GL_PACK_ALIGNMENT, 1); glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, b)
            return IntArray(w * h) { i -> val o = ((h - 1 - i / w) * w + i % w) * 4; (255 shl 24) or (b.get(o).toInt() and 255 shl 16) or (b.get(o + 1).toInt() and 255 shl 8) or (b.get(o + 2).toInt() and 255) }
        } finally { glBindFramebuffer(GL_FRAMEBUFFER, 0); glDeleteFramebuffers(1, fb, 0); glDeleteTextures(1, tex, 0) }
    }

    /**
     * Compara los dos caminos con el fotograma que hay puesto. Tienen que dar casi lo mismo: si no, esta gráfica no entrega bien el
     * vídeo sin convertir, y a partir de ahora se usa el corriente.
     */
    fun check(s: Signal) {
        if (!bare) return
        val a = grab(Recipe(null), s, 48, 27); bare = false; val own = program; program = plain
        val b = grab(Recipe(null), s, 48, 27); var sum = 0L
        for (i in a.indices) for (c in 0..16 step 8) sum += kotlin.math.abs((a[i] shr c and 255) - (b[i] shr c and 255))
        val far = sum / (a.size * 3.0)
        if (far < 24) { bare = true; program = own } else { trusted = false; app.alphareimagined.core.Trace.add("Unconverted video is not reliable on this phone: off by ${far.toInt()}") }
    }

    override fun close() {
        runCatching { aim(null) }
        input.release(); texture.release(); bell.quitSafely()
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, idle); EGL14.eglDestroyContext(display, context); EGL14.eglReleaseThread()
    }

    private companion object { @Volatile var trusted = true }
}
