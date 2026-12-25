package app.alphareimagined.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Point
import android.util.Size as Pixels
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.alphareimagined.core.Aim
import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import app.alphareimagined.link.CamCode
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import zxingcpp.BarcodeReader

/** Lo que sabe el visor: qué ve, qué exposición lleva y entre qué límites. */
@Stable
class Sight {
    /** Esquinas del código en la pantalla, desde arriba a la izquierda y en el sentido del reloj. */
    var quad by mutableStateOf<List<Offset>?>(null)
    var state by mutableStateOf(Aim.State.SEARCH)
    var ev by mutableFloatStateOf(0f)
    var darkest by mutableFloatStateOf(-2f)
    var brightest by mutableFloatStateOf(2f)
    var manual by mutableStateOf(false)
    var ready by mutableStateOf(false)
    internal var hold: (Float) -> Unit = {}
    internal var auto: () -> Unit = {}
}

@Composable
fun ScanScreen(back: () -> Unit, found: (CamCode) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; asked = true }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    var hit by remember { mutableStateOf<CamCode?>(null) }
    var wrong by remember { mutableIntStateOf(0) }
    val sight = remember { Sight() }
    val tick = rememberTick()
    LaunchedEffect(sight.state) { if (sight.state == Aim.State.SEEN) tick(false) }
    LaunchedEffect(hit) { hit?.let { tick(true); delay(950); found(it) } }
    LaunchedEffect(wrong) { if (wrong > 0) { delay(2600); wrong = 0 } }

    ScanView(sight, hit, wrong > 0, back, if (!allowed && asked) ({ ask.launch(Manifest.permission.CAMERA) }) else null) {
        if (allowed) Finder(sight, frozen = hit != null) { text ->
            val code = CamCode.fromQr(text)
            if (code == null) { if (wrong == 0) wrong = 1 } else if (hit == null) hit = code
            code != null
        }
    }
}

@Composable
fun ScanView(sight: Sight, hit: CamCode?, wrong: Boolean, back: () -> Unit, permission: (() -> Unit)?, picture: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            picture()
            Target(sight.quad, if (hit != null) Aim.State.READ else sight.state)
            TopBar(null, back, Modifier.statusBarsPadding())
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, .12f to Color.Black.copy(alpha = .2f), .34f to Color.Black.copy(alpha = .72f), 1f to Color.Black.copy(alpha = .88f)))
                    .navigationBarsPadding().padding(horizontal = 24.dp).padding(top = 44.dp, bottom = 22.dp),
            ) {
                if (sight.ready && hit == null) Exposure(sight, Modifier.padding(bottom = 20.dp))
                val near = hit == null && sight.state == Aim.State.SEEN
                AnimatedContent(Triple(hit, near, wrong), transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "aim") { (h, n, w) ->
                    Column(Modifier.fillMaxWidth().heightIn(min = 76.dp), Arrangement.spacedBy(6.dp)) {
                        T(when { h != null -> h.model ?: h.ssid; n && !w -> say.aimNear; else -> say.aim }, Type.head)
                        T(when { h != null -> say.aimJoining; w -> say.aimWrong; n -> say.aimNearHint; else -> say.aimHint }, Type.body, Color.White.copy(alpha = .75f))
                    }
                }
                permission?.let { Primary(say.cameraPermission, it, Modifier.fillMaxWidth()) }
            }
        }
    }
}

/**
 * El recuadro. En reposo respira en el centro; en cuanto se localiza un código, aunque aún no se pueda leer, se va
 * hasta él y lo cubre con un velo; al leerlo se cierra encima.
 */
@Composable
fun Target(quad: List<Offset>?, state: Aim.State) {
    val accent = tones.accent
    val goal by rememberUpdatedState(quad)
    val stage by rememberUpdatedState(state)
    val breath by rememberInfiniteTransition(label = "rest").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "breath")
    val veil by animateFloatAsState(when (state) { Aim.State.SEARCH -> 0f; Aim.State.SEEN -> 1f; Aim.State.READ -> 2f }, spring(.8f, 260f), label = "veil")
    val burst = remember { Animatable(0f) }
    LaunchedEffect(state) { if (state == Aim.State.READ) burst.animateTo(1f, tween(620)) else burst.snapTo(0f) }
    var size by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
    var at by remember { mutableStateOf<List<Offset>?>(null) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else (now - last) / 1e9f; last = now
            if (size.width > 0f) {
                val to = goal?.let { if (stage == Aim.State.READ) grow(it, 1.10f) else grow(it, 1.22f) } ?: rest(size.width, size.height, breath)
                val from = at
                // Va hacia él deprisa y frena al llegar; si el pulso tiembla, no tiembla con él.
                val k = 1 - exp(-dt * if (goal != null) 13f else 6f)
                at = if (from == null) to else List(4) { from[it] + (to[it] - from[it]) * k }
            }
        }
    }
    Canvas(Modifier.fillMaxSize().onSizeChanged { size = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }) {
        val size = this.size
        val q = at ?: rest(size.width, size.height, 0f)
        val round = side(q) * .12f
        val shape = rounded(q, round)
        drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size)); addPath(shape) }, Color.Black.copy(alpha = .34f + .14f * veil.coerceAtMost(1f)))
        val tint = lerp(Color.White, accent, veil - 1f)
        if (veil > 0f) drawPath(shape, tint.copy(alpha = (.20f * veil.coerceAtMost(1f) + .16f * (veil - 1f).coerceAtLeast(0f))))
        if (veil in .02f..1.4f) {
            // Mientras solo está localizado, el contorno late para pedir que te acerques.
            val p = (breath * 2f) % 1f
            drawPath(rounded(grow(q, 1f + .16f * p), round * (1 + .16f * p)), Color.White.copy(alpha = .5f * (1 - p) * veil.coerceAtMost(1f) * (1 - (veil - 1f).coerceIn(0f, 1f))), style = Stroke(2.dp.toPx()))
        }
        brackets(q, round, (5f + 1.2f * (veil - 1f).coerceIn(0f, 1f)).dp.toPx(), tint)
        if (burst.value > 0f) {
            drawPath(rounded(grow(q, 1f + .42f * burst.value), round * (1 + .42f * burst.value)), accent.copy(alpha = .8f * (1 - burst.value)), style = Stroke(3.dp.toPx()))
            val c = center(q); val r = side(q) * .17f
            val pop = part(burst.value, .05f, .4f)
            drawCircle(accent, r * 1.55f * pop, c); check(c, r * .72f * pop, part(burst.value, .2f, .55f), Color.White)
        }
    }
}

private fun rest(w: Float, h: Float, breath: Float): List<Offset> {
    val s = w * (.62f + .012f * kotlin.math.sin(breath * 2 * Math.PI).toFloat()) / 2; val c = Offset(w / 2, h * .41f)
    return listOf(Offset(c.x - s, c.y - s), Offset(c.x + s, c.y - s), Offset(c.x + s, c.y + s), Offset(c.x - s, c.y + s))
}
private fun center(q: List<Offset>) = Offset(q.sumOf { it.x.toDouble() }.toFloat() / 4, q.sumOf { it.y.toDouble() }.toFloat() / 4)
private fun grow(q: List<Offset>, f: Float): List<Offset> { val c = center(q); return q.map { c + (it - c) * f } }
internal fun side(q: List<Offset>) = (0..3).sumOf { hypot(q[it].x - q[(it + 1) % 4].x, q[it].y - q[(it + 1) % 4].y).toDouble() }.toFloat() / 4

/** Cuadrilátero de esquinas redondeadas, esté como esté de inclinado. */
internal fun rounded(q: List<Offset>, r: Float) = Path().apply {
    for (i in 0..3) {
        val p = q[i]; val a = towards(p, q[(i + 3) % 4], r); val b = towards(p, q[(i + 1) % 4], r)
        if (i == 0) moveTo(a.x, a.y) else lineTo(a.x, a.y)
        quadraticTo(p.x, p.y, b.x, b.y)
    }
    close()
}
private fun towards(p: Offset, to: Offset, d: Float): Offset { val l = hypot(to.x - p.x, to.y - p.y).coerceAtLeast(1f); return p + (to - p) * (d / l).coerceAtMost(.5f) }

internal fun DrawScope.brackets(q: List<Offset>, r: Float, w: Float, color: Color) {
    val arm = side(q) * .26f
    for (i in 0..3) {
        val p = q[i]; val prev = q[(i + 3) % 4]; val next = q[(i + 1) % 4]
        val a = towards(p, prev, arm); val a1 = towards(p, prev, r); val b1 = towards(p, next, r); val b = towards(p, next, arm)
        drawPath(Path().apply { moveTo(a.x, a.y); lineTo(a1.x, a1.y); quadraticTo(p.x, p.y, b1.x, b1.y); lineTo(b.x, b.y) }, color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** La exposición, como el indicador de una cámara: de oscuro a claro, con su aguja. Se arrastra; tocar Auto la suelta. */
@Composable
fun Exposure(sight: Sight, modifier: Modifier = Modifier) {
    val t = tones
    val tick = rememberTick()
    val at by animateFloatAsState(sight.ev, spring(.9f, if (sight.manual) 1800f else 220f), label = "ev")
    val span = (sight.brightest - sight.darkest).coerceAtLeast(.1f)
    fun put(v: Float) { val to = v.coerceIn(sight.darkest, sight.brightest); if ((to * 3).roundToInt() != (sight.ev * 3).roundToInt()) tick(false); sight.hold(to) }
    Row(modifier.fillMaxWidth().height(40.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon(Icons.Sun, null, Modifier.size(20.dp), tint = Color.White.copy(alpha = .8f))
        Canvas(Modifier.weight(1f).height(40.dp).semantics {
            contentDescription = say.exposure; progressBarRangeInfo = ProgressBarRangeInfo(sight.ev, sight.darkest..sight.brightest); setProgress { put(it); true }
        }.pointerInput(span) { detectTapGestures { put(sight.darkest + it.x / size.width * span) } }
            .pointerInput(span) { detectHorizontalDragGestures { c, _ -> c.consume(); put(sight.darkest + c.position.x / size.width * span) } }) {
            val y = size.height * .62f
            fun x(v: Float) = (v - sight.darkest) / span * size.width
            var i = (sight.darkest * 3).roundToInt()
            while (i <= (sight.brightest * 3).roundToInt()) {
                val v = i / 3f; val whole = i % 3 == 0; val near = (1 - abs(v - at) / .8f).coerceAtLeast(0f)
                val h = (if (whole) 13f else 7f).dp.toPx() * (1 + .25f * near)
                drawLine(Color.White.copy(alpha = if (i == 0) .95f else if (whole) .6f else .32f), Offset(x(v), y - h / 2), Offset(x(v), y + h / 2), (if (i == 0) 2.6f else 1.8f).dp.toPx(), StrokeCap.Round)
                i++
            }
            val c = x(at)
            drawLine(t.accent, Offset(c, y - 13.dp.toPx()), Offset(c, y + 11.dp.toPx()), 3.4.dp.toPx(), StrokeCap.Round)
            drawPath(Path().apply { val k = 5.dp.toPx(); moveTo(c - k, y - 21.dp.toPx()); lineTo(c + k, y - 21.dp.toPx()); lineTo(c, y - 14.dp.toPx()); close() }, t.accent)
        }
        Box(Modifier.clip(RoundedCornerShape(11.dp)).background(if (sight.manual) Color.White.copy(alpha = .14f) else Color.White).press({ if (sight.manual) sight.auto() else sight.hold(sight.ev) }).padding(horizontal = 11.dp, vertical = 7.dp)) {
            T(say.auto, Type.small, if (sight.manual) Color.White else Color.Black)
        }
    }
}

/** Resolución en la que se busca el código. Más no lee más lejos: para eso está el zoom. */
private val LOOK = Pixels(1600, 1200)

@Composable
private fun Finder(sight: Sight, frozen: Boolean, onText: (String) -> Boolean) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val stop by rememberUpdatedState(frozen)
    LaunchedEffect(Unit) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        val worker = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val shape = AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape).setResolutionStrategy(ResolutionStrategy(LOOK, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()).build()
        val preview = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(shape).build()).build().also { it.surfaceProvider = view.surfaceProvider }
        try {
            val camera = try { provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) } catch (e: Exception) { Trace.add("Scanner: ${e.message}"); awaitCancellation() }
            val light = camera.cameraInfo.exposureState
            val step = light.exposureCompensationStep.toFloat().takeIf { light.isExposureCompensationSupported && it > 0f } ?: 0f
            val aim = Aim(if (step > 0) maxOf(-4f, light.exposureCompensationRange.lower * step) else 0f, if (step > 0) minOf(2f, light.exposureCompensationRange.upper * step) else 0f)
            var index = Int.MIN_VALUE; var zoom = 1f; var metered = 0L
            fun apply() {
                sight.ev = aim.ev; sight.manual = aim.manual; sight.state = aim.state
                if (step > 0) (aim.ev / step).roundToInt().let { if (it != index) { index = it; camera.cameraControl.setExposureCompensationIndex(it) } }
                val z = aim.zoom.coerceAtMost(camera.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f)
                // El zoom entra poco a poco, o el código se sale del cuadro.
                zoom += (z - zoom) * .22f
                camera.cameraControl.setZoomRatio(zoom.coerceAtLeast(1f))
            }
            sight.darkest = if (step > 0) maxOf(-4f, light.exposureCompensationRange.lower * step) else 0f
            sight.brightest = if (step > 0) minOf(2f, light.exposureCompensationRange.upper * step) else 0f
            sight.hold = { aim.hold(it); apply() }
            sight.auto = { aim.auto(System.currentTimeMillis()); apply() }
            sight.ready = step > 0
            apply()
            val reader = BarcodeReader(BarcodeReader.Options(formats = setOf(BarcodeReader.Format.QR_CODE), tryHarder = true, tryRotate = true, tryDownscale = true, maxNumberOfSymbols = 1, returnErrors = true))
            var frame = 0
            analysis.setAnalyzer(worker) { img ->
                val seen = img.use {
                    // Limpiar el ruido ayuda con pantallas; se hace en uno de cada dos para no perder ritmo.
                    reader.options.tryDenoise = frame++ % 2 == 1
                    runCatching { reader.read(it) }.getOrNull()?.firstOrNull()?.let { r -> Seen(it, r) }
                }
                main.execute {
                    if (stop) return@execute
                    val quad = seen?.on(view.width.toFloat(), view.height.toFloat())
                    // Localizarlo no basta para mover el recuadro a cualquier garabato: tiene que parecer un cuadrado.
                    val fine = quad?.takeIf { seen.text != null || square(it) }
                    val good = fine != null && seen?.text != null && onText(seen.text)
                    aim.look(System.currentTimeMillis(), fine?.let { side(it) / view.width.coerceAtLeast(1) }, good)
                    if (fine != null) sight.quad = fine else if (aim.state == Aim.State.SEARCH) sight.quad = null
                    if (fine != null && !good && System.currentTimeMillis() - metered > 1800) {
                        // Enfoca y mide la luz donde está el código, no en el resto de la habitación.
                        metered = System.currentTimeMillis()
                        val c = center(fine)
                        camera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(view.meteringPointFactory.createPoint(c.x, c.y, .12f)).build())
                    }
                    apply()
                }
            }
            awaitCancellation()
        } finally {
            analysis.clearAnalyzer()
            provider.unbindAll()
            worker.shutdown()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

/** Un código en un fotograma. Las esquinas vienen ya con la imagen de pie. */
private class Seen(img: ImageProxy, r: BarcodeReader.Result) {
    private val upright = img.imageInfo.rotationDegrees % 180 != 0
    private val w = if (upright) img.cropRect.height() else img.cropRect.width()
    private val h = if (upright) img.cropRect.width() else img.cropRect.height()
    private val corners = r.position.run { listOf(topLeft, topRight, bottomRight, bottomLeft) }.map { Point(it) }
    val text = r.text?.takeIf { r.error == null && it.isNotEmpty() }
    fun on(vw: Float, vh: Float) = corners.map { fill(it.x.toFloat(), it.y.toFloat(), w.toFloat(), h.toFloat(), vw, vh) }
}

/** De la imagen a la vista que la llena recortando lo que sobra. */
internal fun fill(x: Float, y: Float, w: Float, h: Float, vw: Float, vh: Float): Offset {
    val s = maxOf(vw / w, vh / h)
    return Offset(x * s + (vw - w * s) / 2, y * s + (vh - h * s) / 2)
}

internal fun square(q: List<Offset>): Boolean {
    val l = (0..3).map { hypot(q[it].x - q[(it + 1) % 4].x, q[it].y - q[(it + 1) % 4].y) }
    return l.min() > 24f && l.max() / l.min() < 2.2f
}
