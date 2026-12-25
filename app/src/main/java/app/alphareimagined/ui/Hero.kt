package app.alphareimagined.ui

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.core.CubicBezierEasing
import app.alphareimagined.core.Link
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.alphareimagined.core.say
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Dónde está la cámara: de frente en la portada, sobre la mesa con el cable o de espaldas enseñando la pantalla. */
enum class Pose { HOME, CABLE, WIFI }

/** Los fotogramas de los recorridos. Se descodifican por delante de la animación y se sueltan solos. */
internal class Reel(private val assets: AssetManager) {
    private val cache = object : LruCache<String, ImageBitmap>(90 shl 20) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
    }
    val plan = Plan(assets)

    /** Esquinas de la pantalla trasera en cada fotograma, o null si no se ve. */
    val lcd: List<List<Offset>?> = JSONArray(assets.open("move/lcd.json").bufferedReader().use { it.readText() }).let { a ->
        List(a.length()) { i -> a.optJSONArray(i)?.let { q -> List(4) { k -> q.getJSONArray(k).let { p -> Offset(p.getDouble(0).toFloat(), p.getDouble(1).toFloat()) } } } }
    }
    val turns = lcd.size - 1

    fun turn(i: Int) = "move/w%02d".format(i)
    fun table(i: Int) = when { i <= 0 -> turn(0); i >= RISE -> "scene/c%02d".format((i - RISE).coerceAtMost(plan.last)); else -> "move/u%02d".format(i) }

    fun ready(name: String): ImageBitmap? = cache[name]

    suspend fun load(name: String): ImageBitmap? = cache[name] ?: withContext(Dispatchers.Default) {
        runCatching { assets.open("$name.webp").use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull()
    }?.also { cache.put(name, it) }

    /** Por parejas y en orden: el que antes va a salir, antes. */
    suspend fun ahead(names: List<String>) = coroutineScope {
        for (pair in names.chunked(2)) pair.map { async { load(it) } }.awaitAll()
    }

    companion object {
        /** Fotogramas desde la portada hasta la mesa. El siguiente ya es el primero de la escena del cable. */
        const val RISE = 23
        private const val QUICK = 7
    }

    /** Lo que hace falta para que cualquiera de los dos giros arranque al instante. */
    fun likely() = (1..QUICK).flatMap { listOf(turn(it), table(it)) }
}

@Stable
class HeroState(pose: Pose = Pose.HOME, greet: Boolean = false) {
    /** 0 de frente, 1 sobre la mesa con el cable suelto, 2 enchufado. */
    internal val cable = Animatable(if (pose == Pose.CABLE) 1f else 0f)
    /** 0 de frente, 1 de espaldas. */
    internal val back = Animatable(if (pose == Pose.WIFI || greet) 1f else 0f)
    /** Lo que se añade encima al llegar: el móvil que encuadra, la luz del cable. */
    internal val extra = Animatable(0f)
    internal val loop = Animatable(0f)
    /** La vuelta de bienvenida enseña el logotipo en la pantalla en lugar del código. */
    internal var greeting by mutableStateOf(greet)

    // Huecos que dejan las pantallas, en píxeles desde arriba.
    internal var home by mutableFloatStateOf(Float.NaN)
    internal var tab by mutableFloatStateOf(Float.NaN)
    internal var width by mutableFloatStateOf(0f)

    internal var host: LayoutCoordinates? = null
    internal fun top(c: LayoutCoordinates) = host?.takeIf { it.isAttached && c.isAttached }?.localPositionOf(c, Offset.Zero)?.y

    private var film: Reel? = null
    internal fun reel(assets: AssetManager) = film ?: Reel(assets).also { film = it }

    /** La cámara se acaba de desconectar: por dónde lo estaba, mientras dura la despedida. */
    var leaving by mutableStateOf<Link?>(null); private set
    internal val veil = Animatable(1f)
    fun farewell(link: Link) { leaving = link }
    internal fun gone() { leaving = null }

    internal val away get() = maxOf(cable.value.coerceAtMost(1f), back.value)
}

/** Reserva sitio para la cámara en la portada: va centrada en el hueco. */
fun Modifier.heroHome(s: HeroState) = onGloballyPositioned { c -> s.top(c)?.let { s.home = it + c.size.height / 2f } }
/** Reserva sitio en las pantallas de conexión: va pegada arriba. */
fun Modifier.heroTab(s: HeroState) = onGloballyPositioned { c -> s.top(c)?.let { s.tab = it } }

/** true si el usuario ha quitado las animaciones en los ajustes del móvil. */
private suspend fun still() = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f

private const val SPIN = 1050
private const val CRANE = 1000

/**
 * La cámara que acompaña a la portada y a las dos formas de conectar. Es siempre la misma: gira y se
 * recoloca al cambiar de pantalla, y al salir deshace el camino.
 */
@Composable
fun Hero(s: HeroState, pose: Pose, connected: Boolean, visible: Boolean, modifier: Modifier = Modifier) {
    val assets = LocalContext.current.assets
    val reel = remember { s.reel(assets) }
    val tm = rememberTextMeasurer()
    val props = rememberProps()
    val t = tones
    val qr = remember { QRCodeWriter().encode("W01:S:AR16;P:reimagined;C:ALPHA;", BarcodeFormat.QR_CODE, 0, 0).let { m -> List(m.height) { y -> BooleanArray(m.width) { x -> m.get(x, y) } } } }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var seen by remember { mutableStateOf(-1) }

    val showing by rememberUpdatedState(visible)
    // El fotograma que toca; si aún no está descodificado, se queda el anterior.
    LaunchedEffect(Unit) {
        snapshotFlow { Triple(s.cable.value, s.back.value, frame == null || !(s.cable.isRunning || s.back.isRunning)) }.collect { (c, b, wait) ->
            val turning = b > 0f
            val i = if (turning) (b * reel.turns).roundToInt() else if (c <= 1f) (c * Reel.RISE).roundToInt() else Reel.RISE + ((c - 1) * reel.plan.last).roundToInt()
            val name = if (turning) reel.turn(i) else reel.table(i)
            (reel.ready(name) ?: if (wait) reel.load(name) else null)?.let { frame = it; seen = if (turning) i else -1 }
        }
    }
    LaunchedEffect(pose, pose == Pose.CABLE && connected, s.leaving) {
        suspend fun front() {
            if (s.extra.value > 0f) s.extra.animateTo(0f, tween(180))
            if (s.cable.value > 1f) s.cable.animateTo(1f, tween((260 * (s.cable.value - 1)).toInt(), easing = Ease))
            if (s.cable.value > 0f) launch { reel.ahead((Reel.RISE downTo 0).map(reel::table)) }
            if (s.back.value > 0f) launch { reel.ahead((reel.turns downTo 0).map(reel::turn)) }
            if (s.cable.value > 0f) s.cable.animateTo(0f, tween((CRANE * s.cable.value).toInt(), easing = LinearEasing))
            if (s.back.value > 0f) s.back.animateTo(0f, tween(((if (s.greeting) SPIN * 1.4f else SPIN * 1f) * s.back.value).toInt(), easing = LinearEasing))
            s.greeting = false
        }
        when (pose) {
            Pose.HOME -> {
                s.leaving?.let { by ->
                    // Se corta a la cámara conectada, se ve cómo se suelta y vuelve de frente.
                    if (still()) { s.gone(); return@let }
                    if (s.cable.value == 0f && s.back.value == 0f && frame != null) s.veil.animateTo(0f, tween(150))
                    s.greeting = false
                    if (by == Link.USB) { reel.load(reel.table(Reel.RISE + reel.plan.last)); s.back.snapTo(0f); s.cable.snapTo(2f) } else { reel.load(reel.turn(reel.turns)); s.cable.snapTo(0f); s.back.snapTo(1f) }
                    s.extra.snapTo(1f); s.loop.snapTo(0f)
                    launch { reel.ahead(if (by == Link.USB) (Reel.RISE + reel.plan.last downTo 0).map(reel::table) else (reel.turns downTo 0).map(reel::turn)) }
                    s.veil.animateTo(1f, tween(200))
                    s.loop.animateTo(1f, tween(if (by == Link.USB) 720 else 980, easing = LinearEasing))
                    if (by == Link.USB) { s.cable.animateTo(1f, tween(430, easing = CubicBezierEasing(.5f, -.28f, .3f, 1f))); s.extra.snapTo(0f); delay(60) }
                    front()
                    s.extra.snapTo(0f)
                    s.gone()
                }
                if (s.greeting) { reel.load(reel.turn(reel.turns)); launch { reel.ahead((reel.turns downTo 0).map(reel::turn)) }; delay(420) }
                front()
                reel.ahead(reel.likely())
            }
            Pose.CABLE -> {
                // Abierta directamente por el cable: sin saludo.
                if (s.greeting) { s.back.snapTo(0f); s.greeting = false }
                if (s.back.value > 0f) front()
                launch { reel.ahead((0..Reel.RISE + reel.plan.last).map(reel::table)) }
                if (s.cable.value < 1f) s.cable.animateTo(1f, tween((CRANE * (1 - s.cable.value)).toInt(), easing = LinearEasing))
                if (connected) {
                    s.cable.animateTo(2f, tween((560 * (2 - s.cable.value)).toInt().coerceAtLeast(1), easing = Ease))
                    s.extra.animateTo(1f, tween(300))
                    if (still()) { s.loop.snapTo(.5f); awaitCancellation() }
                    while (true) { s.loop.snapTo(0f); s.loop.animateTo(1f, tween(1500, easing = LinearEasing)) }
                } else if (still()) { s.cable.snapTo(2f); awaitCancellation() } else while (true) {
                    // Esperando el cable de verdad, este enseña cómo va.
                    s.extra.animateTo(0f, tween(200))
                    s.cable.animateTo(2f, tween(760, easing = Ease))
                    s.loop.snapTo(0f); s.extra.snapTo(1f)
                    s.loop.animateTo(1f, tween(1500, easing = LinearEasing))
                    delay(900)
                    s.extra.animateTo(0f, tween(200))
                    s.cable.animateTo(1f, tween(520, easing = Ease))
                    delay(900)
                }
            }
            Pose.WIFI -> {
                if (s.cable.value > 0f) front()
                s.greeting = false
                launch { reel.ahead((0..reel.turns).map(reel::turn)) }
                if (s.back.value < 1f) s.back.animateTo(1f, tween((SPIN * (1 - s.back.value)).toInt(), easing = LinearEasing))
                s.loop.snapTo(0f); s.extra.snapTo(1f)
                // Una vez cada vez que se llega a la pestaña del código.
                snapshotFlow { showing }.collectLatest { if (it) s.loop.tell(WifiWay.QR) }
            }
        }
    }

    val shown by animateFloatAsState(if (visible && frame != null) 1f else 0f, tween(220), label = "hero")
    val density = LocalDensity.current
    Box(modifier.fillMaxSize().onSizeChanged { s.width = it.width.toFloat() }) {
        val w = s.width
        if (w == 0f || shown == 0f) return@Box
        val h = w * reel.plan.aspect
        Canvas(Modifier.fillMaxWidth().height(with(density) { h.toDp() }).offset {
            val home = if (s.home.isNaN()) s.tab else s.home - h / 2
            val tab = if (s.tab.isNaN()) home else s.tab
            val f = s.away
            IntOffset(0, if (home.isNaN()) 0 else (home + (tab - home) * f * f * (3 - 2 * f)).roundToInt())
        }.graphicsLayer { alpha = if (s.home.isNaN() && s.tab.isNaN()) 0f else shown * s.veil.value }.fadeBottom(.07f)) {
            frame?.let { drawImage(it, dstSize = IntSize(w.toInt(), h.toInt()), filterQuality = FilterQuality.High) }
            reel.lcd.getOrNull(seen)?.let { q ->
                val lit = part(s.back.value, .72f, 1f)
                if (lit > 0f) back(q, w, lit) { if (s.greeting) logo(t.accent) else if (s.leaving != null) signOff(s.loop.value, t.accent) else menu(tm, qr) }
            }
            if (s.back.value >= 1f && s.extra.value > 0f && !s.greeting && s.leaving == null) finder(props, qr, w, s.loop.value, s.extra.value, t.accent, if (t.dark) .6f else .33f)
            if (s.leaving == Link.USB) { if (s.cable.value > 1f && s.extra.value > 0f) unplug(reel.plan, w, s.loop.value, s.cable.value - 1f, t.accent) }
            else if (s.cable.value > 1.92f && s.extra.value > 0f) {
                val heads = if (connected) floatArrayOf(s.loop.value, (s.loop.value + .5f) % 1f) else floatArrayOf(part(s.loop.value, 0f, .75f))
                screen(reel.plan, w, s.extra.value * (if (connected) 1f else part(s.loop.value, .6f, .85f)), emptyList(), 0f, true, t.accent)
                light(reel.plan, w, s.extra.value * (if (connected) 1f else 1 - part(s.loop.value, .7f, .9f)), heads)
            }
        }
    }
}

// Pantalla trasera antes de ponerla en perspectiva: 100 px por centímetro.
private const val LW = 766f
private const val LH = 508f

private inline fun DrawScope.back(q: List<Offset>, w: Float, lit: Float, content: DrawScope.() -> Unit) {
    val to = FloatArray(8) { if (it % 2 == 0) q[it / 2].x * w else q[it / 2].y * w }
    val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, LW, 0f, LW, LH, 0f, LH), 0, to, 0, 4) }
    drawIntoCanvas { it.nativeCanvas.save(); it.nativeCanvas.concat(m); it.nativeCanvas.saveLayerAlpha(0f, 0f, LW, LH, (lit * 255).toInt()) }
    clipPath(box(LW / 2, LH / 2, LW, LH, 14f)) {
        drawRect(Color(0xFF0E0F10), size = Size(LW, LH))
        content()
        drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = .09f), Color.Transparent), Offset(LW * .1f, 0f), Offset(LW * .5f, LH)), size = Size(LW, LH))
    }
    drawIntoCanvas { it.nativeCanvas.restore(); it.nativeCanvas.restore() }
}

private fun DrawScope.logo(accent: Color) = translate(LW / 2 - 150f, LH / 2 - 150f) { mark(300f, accent) }

private fun DrawScope.menu(tm: TextMeasurer, qr: List<BooleanArray>) {
    code(qr, Offset(46f, 82f), 344f)
    label(tm, say.lcdConnect, Offset(428f, 140f), 50f, Color.White)
    label(tm, "DIRECT-AR16", Offset(428f, 296f), 38f, Color(0xFFA2A5A9))
}

/** El móvil sube, localiza el código, el recuadro se engancha a él, se acerca y lo lee. Lo mismo que hace el escáner. */
private fun DrawScope.finder(props: Props, qr: List<BooleanArray>, w: Float, loop: Float, stay: Float, accent: Color, dark: Float) {
    val u = w / 14.6f
    val up = ramp(loop, .03f, .24f) * stay
    if (up <= 0f) return
    val seen = ramp(loop, .27f, .37f)
    val close = ramp(loop, .40f, .62f)
    val got = ramp(loop, .64f, .70f)
    val ph = Offset((9.2f - 2.2f * up) * u, (24f - 9.4f * up) * u)
    rotate(8f * (1 - up), ph) {
        shadow(box(ph.x, ph.y, 7.2f * u, 15.4f * u, 1.1f * u), .45f * u, .7f * u, dark)
        sprite(props.phone, ph, 8.3f * u, 16.6f * u)
        val scr = box(ph.x, ph.y, 6.74f * u, 15.04f * u, .86f * u)
        drawPath(scr, Color(0xFF17181A))
        clipPath(scr) {
            // Lo que ve el móvil: el código primero pequeño y ladeado, luego llenando el cuadro.
            val side = (2.1f + 1.75f * close) * u
            val c = Offset(ph.x + (1 - up) * 1.6f * u + (1 - close) * .75f * u, ph.y - 4.05f * u + (1 - close) * .55f * u + kotlin.math.sin(loop * 34f) * .05f * u * (1 - close))
            val lean = 9f * (1 - close)
            rotate(lean, c) { code(qr, Offset(c.x - side / 2, c.y - side / 2), side) }
            fun square(o: Offset, s: Float, deg: Float) = Math.toRadians(deg.toDouble()).let { a -> val ca = kotlin.math.cos(a).toFloat(); val sa = kotlin.math.sin(a).toFloat(); listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (x, y) -> Offset(o.x + (x * ca - y * sa) * s / 2, o.y + (x * sa + y * ca) * s / 2) } }
            val rest = square(Offset(ph.x, ph.y - 4.05f * u), 5.3f * u, 0f); val on = square(c, side * 1.2f, lean)
            val q = List(4) { rest[it] + (on[it] - rest[it]) * seen }
            val tint = lerp(Color.White, accent, got)
            val shape = rounded(q, side(q) * .12f)
            if (seen > 0f) drawPath(shape, tint.copy(alpha = (.24f + .14f * got) * seen))
            brackets(q, side(q) * .12f, .17f * u, tint)
            if (got > 0f) { drawCircle(accent, .82f * u * got, c); check(c, .38f * u, part(loop, .68f, .74f) * got, Color.White) }
        }
    }
}

/** Última luz por el cable: sale del móvil, vuelve a la cámara y la pantalla se apaga. */
private fun DrawScope.unplug(plan: Plan, w: Float, loop: Float, plugged: Float, accent: Color) {
    val lit = (1 - ramp(loop, .45f, 1f)) * plugged
    screen(plan, w, lit, emptyList(), 0f, true, accent)
    if (loop < 1f) light(plan, w, 1 - part(loop, .8f, 1f), floatArrayOf(1 - loop))
}

/** La pantalla trasera se despide: las ondas se recogen en un punto y se cierra como un televisor antiguo. */
private fun DrawScope.signOff(p: Float, accent: Color) {
    val c = Offset(LW / 2, LH / 2)
    val fold = 1 - ramp(p, 0f, .52f)
    for (k in 1..3) {
        val a = ((fold * 3.4f) - (3 - k) * .55f - .2f).coerceIn(0f, 1f)
        val r = 62f * k * (.35f + .65f * fold) + 20f
        if (a > 0f) drawArc(accent.copy(alpha = a), 225f, 90f, false, Offset(c.x - r, c.y + 60f - r), Size(r * 2, r * 2), style = Stroke(22f, cap = StrokeCap.Round))
    }
    val shut = part(p, .5f, .8f)
    if (shut < 1f) drawCircle(accent, 20f * (1 - shut * .6f), Offset(c.x, c.y + 60f * (1 - ramp(p, .3f, .5f))))
    if (shut > 0f) { val o = 1 - part(p, .74f, 1f); val half = LW * .46f * (if (shut < .5f) shut * 2 else (1 - shut) * 2 + .02f); drawLine(Color.White.copy(alpha = o), Offset(c.x - half, c.y), Offset(c.x + half, c.y), 6f * o + 1f, StrokeCap.Round) }
}
