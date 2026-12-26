package app.alphareimagined.core

import app.alphareimagined.core.Lane.Priority
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Dónde acaba una foto recién hecha: se escribe en [sink] y al terminar se avisa con [done]. */
class Catch(val sink: Sink, val done: (whole: Boolean) -> Unit)

/**
 * La cámara manejada desde el móvil, por cable o por Wi-Fi: manda lo que ve, obedece al disparador y se deja cambiar
 * los ajustes. Solo se le envían valores que ella misma ha ofrecido, y todo botón que se pulsa se suelta.
 */
class Remote private constructor(private val client: PtpClient, private val lane: Lane, val link: Link, first: Panel) : Closeable {
    private val state = MutableStateFlow(true)
    private val _panel = MutableStateFlow(first)
    private val _live = MutableSharedFlow<ByteArray>(1, 1, BufferOverflow.DROP_OLDEST)
    private val opened = System.nanoTime()
    /** Una orden cada vez: medio disparo de una mezclado con el de otra deja la cámara a medias. */
    private val hand = Mutex()

    val alive: StateFlow<Boolean> = state
    val model get() = client.model
    val panel: StateFlow<Panel> = _panel
    /** Lo que ve la cámara, fotograma a fotograma en JPEG. Quien no llega a tiempo se salta los que haga falta. */
    val live: SharedFlow<ByteArray> = _live
    private val _marks = MutableStateFlow<List<Mark>>(emptyList())
    /** Los recuadros de enfoque que manda la cámara con cada fotograma. Vacío si no los manda. */
    val marks: StateFlow<List<Mark>> = _marks
    private var told = false
    private val eyes = java.util.concurrent.atomic.AtomicInteger()
    /** Alguien está mirando. Sin nadie delante no se pide imagen y la batería lo agradece. */
    val watching get() = eyes.get() > 0
    /** Se cuentan: al pasar de una pantalla a otra, durante un momento miran las dos. */
    fun look(on: Boolean) { if (on) eyes.incrementAndGet() else eyes.decrementAndGet() }

    private suspend fun <T> on(p: Priority, block: () -> T): T = lane.run(p) {
        try {
            block()
        } catch (e: CameraError) {
            throw e
        } catch (e: SinkError) {
            throw e
        } catch (e: IOException) {
            Trace.add("Remote connection lost: ${e.javaClass.simpleName} ${e.message}")
            state.value = false
            throw e
        } catch (e: RuntimeException) {
            throw BadReply(e)
        }
    }

    private suspend fun refresh(p: Priority = Priority.FETCH) {
        val l = on(p) { try { Prop.list(client.props()) } catch (_: PtpError) { emptyList() } }
        if (l.isNotEmpty()) _panel.value = Panel(l)
    }

    /** Mientras dure la sesión: imagen, ajustes y recoger las fotos que la cámara tenga listas. */
    suspend fun run(catcher: (Shot) -> Catch) {
        var due = 0L
        var blank = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val now = System.nanoTime() / 1_000_000
            if (now >= due) { refresh(); due = now + if (watching) 450 else 1200 }
            if (_panel.value.waiting) gather(catcher)
            if (!watching) { delay(200); continue }
            val whole = on(Priority.BROWSE) { try { client.raw(LIVE) } catch (_: PtpError) { null } }
            val f = whole?.let(::frame)
            if (f != null) { blank = 0; _marks.value = Sights.read(whole); tell(whole); _live.emit(f) } else { if (blank++ == 40) Trace.add("The camera sends no live view"); delay(if (blank < 40) 40 else 300) }
        }
    }

    /** Una vez por sesión se apunta qué acompaña a la imagen: cada cuerpo manda una cosa. */
    private fun tell(b: ByteArray) {
        if (told || b.size < 16) return
        told = true
        val h = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val at = h.getInt(0); val more = h.getInt(8); val n = h.getInt(12)
        val seen = if (at in 16 until b.size && more in 16 until b.size && n in 1..4096 && more + n <= b.size) b.copyOfRange(more, more + minOf(n, 120)).joinToString("") { "%02x".format(it) } else "none"
        Trace.add("Live view: image at $at, ${_marks.value.size} focus frames, data $seen")
    }

    /** La cámara guarda en memoria una copia de cada disparo hasta que se recoge: si se deja, se llena y deja de disparar. */
    private suspend fun gather(catcher: (Shot) -> Catch) {
        for (n in 0 until 12) {
            val entry = on(Priority.FETCH) { try { client.info(READY) } catch (_: PtpError) { null } }
            val shot = (entry as? PtpClient.File)?.shot
            if (shot == null) { delay(150); refresh(); if (!_panel.value.waiting) return else continue }
            val into = catcher(shot)
            var whole = false
            try { on(Priority.FETCH) { client.fetch(READY, into.sink) }; whole = true } catch (e: CameraError) { Trace.add("${shot.name}: not received, ${e.message}") } finally { into.done(whole) }
            refresh()
            if (!_panel.value.waiting) return
        }
    }

    // Botones

    private suspend fun press(code: Int, value: Long, type: Int = Prop.U16) = on(Priority.OPEN) { client.press(code, Prop.pack(type, value)) }
    private suspend fun quietly(code: Int, value: Long, type: Int = Prop.U16) = try { press(code, value, type); true } catch (e: PtpError) { Trace.add("Button %04X refused: ${hex(e.code)}".format(code)); false }

    /** Recién abierta, la ZV-E10 tarda unos tres segundos en admitir el primer disparo. */
    private suspend fun settled() { delay((SETTLE - (System.nanoTime() - opened) / 1_000_000).coerceAtLeast(0)) }

    /**
     * El disparador, en sus dos tiempos. A medias enfoca, y así se queda mientras [full] no conteste: con true aprieta del
     * todo, con false suelta sin hacer la foto. Con [hold] sigue apretado mientras dure, para las ráfagas. Devuelve false si
     * la cámara se ha negado.
     */
    suspend fun shoot(full: suspend () -> Boolean = { true }, hold: suspend () -> Unit = {}): Boolean = hand.withLock {
        settled()
        try {
            if (!quietly(HALF, DOWN)) return@withLock false
            val go = coroutineScope {
                val aimed = MutableStateFlow(_panel.value.manualFocus)
                // Lo que diga de antes de apretar no cuenta: se mira de nuevo, y se sigue mirando mientras dure.
                val watch = launch { delay(120); while (true) { refresh(Priority.OPEN); if (_panel.value.focus == Focus.LOCKED || _panel.value.focus == Focus.FAILED) aimed.value = true; delay(60) } }
                val go = full()
                if (go) withTimeoutOrNull(AIMING) { aimed.first { it } }
                watch.cancel()
                go
            }
            if (!go) return@withLock true
            val ok = quietly(FULL, DOWN)
            delay(60)
            if (ok) hold()
            ok
        } finally {
            release()
        }
    }

    private suspend fun release() = withContext(NonCancellable) { runCatching { quietly(FULL, UP); delay(60); quietly(HALF, UP) }; Unit }

    /** Medio disparo: enfoca y se queda ahí mientras dure [hold]. */
    suspend fun focus(hold: suspend () -> Unit) = hand.withLock { try { quietly(HALF, DOWN); hold() } finally { withContext(NonCancellable) { runCatching { quietly(HALF, UP) } } } }

    /** Enfocar en un punto de la imagen, de 0 a 1 en cada eje. */
    suspend fun aim(x: Float, y: Float): Boolean {
        val spot = ((x.coerceIn(0f, 1f) * 639).toLong() shl 16) or (y.coerceIn(0f, 1f) * 479).toLong()
        val p = _panel.value
        if (p.at(TOUCHABLE)?.now == 1L && hand.withLock { quietly(TOUCH, spot, Prop.U32) }) return true
        // Sin enfoque táctil, se mueve la zona de enfoque; para eso tiene que haber una que se pueda mover.
        val area = p[Knob.AREA]
        if (area != null && area.now.toInt() !in SPOTS) set(Knob.AREA, area.values.firstOrNull { it == 0x102L } ?: area.values.firstOrNull { it.toInt() in SPOTS } ?: return false)
        if (!hand.withLock { quietly(SPOT, spot, Prop.U32) }) return false
        focus { withTimeoutOrNull(AIMING) { delay(150); while (_panel.value.focus != Focus.LOCKED) { refresh(Priority.OPEN); delay(60) } } }
        return true
    }

    @Volatile private var rolling = false
    /** Grabando, según la cámara o, si no lo dice, según lo último que se le pidió. */
    val recording get() = if (_panel.value.saysRecording) _panel.value.recording else rolling

    /**
     * Empieza o termina de grabar. Hay cuerpos que graban mientras el botón está «pulsado» y otros en los que cada
     * pulsación cambia: se prueba lo primero y, si no responde, lo segundo.
     */
    suspend fun record(on: Boolean): Boolean = hand.withLock {
        settled()
        suspend fun reached(ms: Long) = !_panel.value.saysRecording || withTimeoutOrNull(ms) { while (true) { refresh(Priority.OPEN); if (_panel.value.recording == on) break; delay(120) }; true } == true
        if (_panel.value.saysRecording && _panel.value.recording == on) return@withLock true
        quietly(MOVIE, if (on) DOWN else UP)
        if (!reached(1500)) {
            if (on) quietly(MOVIE, UP) else { quietly(MOVIE, DOWN); delay(80); quietly(MOVIE, UP) }
            if (!reached(1800)) return@withLock false
        }
        rolling = on
        true
    }

    /** Hacia dónde acerca cada signo: no todos los cuerpos están de acuerdo, se comprueba mirando cómo cambia. */
    private var tele = 1L
    suspend fun zoom(closer: Boolean, hold: suspend () -> Unit) = hand.withLock {
        val from = place()
        try {
            quietly(ZOOM, if (closer) tele else -tele, Prop.I8)
            hold()
        } finally {
            withContext(NonCancellable) { runCatching { quietly(ZOOM, 0, Prop.I8) } }
        }
        refresh(Priority.OPEN)
        val to = place()
        if (from != null && to != null && from != to && (to > from) != closer) { tele = -tele; Trace.add("Zoom runs the other way on this camera") }
    }
    private fun place() = _panel.value.let { it.at(0xD25C)?.now ?: it.at(0xD25D)?.now?.and(0xFFFF) }

    // Ajustes

    /** Ajustes que no admiten un valor concreto y hay que llevar paso a paso. */
    private val stepped = HashSet<Int>()

    /** Cambia un ajuste y espera a verlo cambiado. false si la cámara lo ha dejado como estaba. */
    suspend fun set(k: Knob, v: Long): Boolean = hand.withLock {
        val p = _panel.value[k] ?: return@withLock false
        if (p.now == v) return@withLock true
        if (p.code !in stepped) {
            val taken = on(Priority.OPEN) { try { client.set(p.code, p.pack(v)); true } catch (e: PtpError) { Trace.add("$k = $v refused: ${hex(e.code)}"); false } }
            if (taken && changed(k, p.now, 1100)) return@withLock true
            if (k !in STEPS) return@withLock false
            Trace.add("$k does not take a value: going step by step")
            stepped += p.code
        }
        step(k, v)
    }

    private suspend fun changed(k: Knob, from: Long, ms: Long) = withTimeoutOrNull(ms) { while (true) { delay(90); refresh(Priority.OPEN); if (_panel.value[k]?.now != from) break }; true } == true

    private suspend fun step(k: Knob, to: Long): Boolean {
        val scale = Panel.choices(k, _panel.value[k] ?: return false)
        fun at() = _panel.value[k]?.let { p -> scale.indexOf(p.now) } ?: -1
        val goal = scale.indexOf(to)
        if (goal < 0) return false
        var sign = 1L
        for (n in 0 until scale.size * 2) {
            val i = at()
            if (i == goal) return true
            val was = _panel.value[k]!!
            press(was.code, if (goal > i) sign else -sign, Prop.I8)
            if (!changed(k, was.now, 900)) return false
            // El primer paso dice si para esta cámara «más» es hacia donde creíamos.
            if (n == 0 && i >= 0 && at() >= 0 && abs(at() - goal) > abs(i - goal)) sign = -sign
        }
        return at() == goal
    }

    /** Suelta la cámara: vuelve a mandar ella. */
    suspend fun leave() {
        eyes.set(0)
        withTimeoutOrNull(2500) {
            runCatching { on(Priority.OPEN) { if (Op.SONY_SET in client.operations && _panel.value.at(PRIORITY) != null) runCatching { client.set(PRIORITY, byteArrayOf(0)) }; client.leave() } }
        }
    }

    override fun close() { state.value = false; lane.close(); client.close() }

    companion object {
        private const val LIVE = -0x3FFE // 0xFFFFC002
        private const val READY = -0x3FFF // 0xFFFFC001
        private const val HALF = 0xD2C1; private const val FULL = 0xD2C2; private const val MOVIE = 0xD2C8
        private const val SPOT = 0xD2DC; private const val ZOOM = 0xD2DD; private const val TOUCH = 0xD2E4
        private const val TOUCHABLE = 0xD284; private const val PRIORITY = 0xD25A
        private const val DOWN = 2L; private const val UP = 1L
        private const val SETTLE = 3000L; private const val AIMING = 1500L
        private val SPOTS = 0x101..0x104
        private val STEPS = setOf(Knob.APERTURE, Knob.SHUTTER, Knob.ISO, Knob.EV)

        /** El JPG que hay dentro de la respuesta: delante lleva dónde empieza, cuánto ocupa y los datos del enfoque. */
        internal fun frame(b: ByteArray): ByteArray? {
            if (b.size < 16) return null
            val h = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val at = h.getInt(0); val n = h.getInt(4)
            if (at in 8 until b.size && n > 0 && at + n.toLong() <= b.size && b.isJpeg(at)) return b.copyOfRange(at, at + n)
            for (i in 0 until b.size - 3) if (b.isJpeg(i) && b[i + 2] == 0xFF.toByte()) return if (i == 0) b else b.copyOfRange(i, b.size)
            return null
        }

        /** Bloqueante: entra en modo remoto y comprueba que la cámara enseña sus ajustes. */
        fun open(link: Link, transport: PtpTransport): Remote {
            val client = PtpClient(transport)
            try {
                client.openRemote()
                var panel = Panel()
                for (n in 0 until 12) {
                    panel = Panel(try { Prop.list(client.props()) } catch (_: PtpError) { emptyList() })
                    if (panel.known) break
                    Thread.sleep(150)
                }
                if (!panel.known) throw RemoteRefused()
                Trace.add("Remote settings: $panel")
                // Sin esto hay cuerpos que solo hacen caso a sus propios diales.
                if (panel.at(PRIORITY)?.now == 0L) runCatching { client.set(PRIORITY, byteArrayOf(1)) }
                return Remote(client, Lane("remote"), link, panel)
            } catch (e: Throwable) {
                Trace.add("Remote control not available: ${e.message ?: e}")
                runCatching { client.leave() }
                transport.close()
                throw if (e is RuntimeException) BadReply(e) else e
            }
        }
    }
}
