package app.alphareimagined.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Copy
import app.alphareimagined.Gatherer
import app.alphareimagined.Gathering
import app.alphareimagined.Hub
import app.alphareimagined.Sweep
import app.alphareimagined.core.Shot
import app.alphareimagined.core.rawWithJpeg
import app.alphareimagined.core.say
import kotlinx.coroutines.launch

/** Un montón de fotos que se puede borrar de una vez. [partner], si son RAW que sobran por tener su JPG, dice cuál es el de cada uno. */
class Heap(val icon: ImageVector, val title: String, val note: String?, val shots: List<Shot>, val partner: Map<Shot, Shot> = emptyMap())

/**
 * Los montones que se ofrecen: lo elegido, lo que ya está en el móvil, las casi iguales menos la más nítida de cada serie,
 * la carpeta abierta, los RAW que tienen su JPG y lo antiguo. Con [raw], esos van los primeros.
 */
internal fun heaps(chosen: List<Shot>, folder: Pair<String, List<Shot>>?, all: List<Shot>, saved: Set<String>, spare: List<Shot>, raw: Boolean = false): List<Heap> = buildList {
    val pairs = rawWithJpeg(all)
    fun raws() { if (pairs.isNotEmpty()) add(Heap(Icons.Pair, say.sweepPaired, say.sweepPairedNote, pairs.keys.toList(), pairs)) }
    if (raw) raws()
    if (chosen.isNotEmpty()) add(Heap(Icons.Check, say.sweepChosen, null, chosen))
    if (folder != null && folder.second.isNotEmpty()) add(Heap(Icons.Folder, folder.first, null, folder.second))
    if (spare.isNotEmpty()) add(Heap(Icons.Alike, say.sweepAlike, say.sweepAlikeNote, spare))
    val have = all.filter { it.key in saved }
    if (have.isNotEmpty()) add(Heap(Icons.Phone, say.sweepCopied, null, have))
    if (!raw) raws()
    val limit = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
    val old = all.filter { it.takenAt in 1 until limit }
    if (old.isNotEmpty() && old.size < all.size) add(Heap(Icons.Clock, say.sweepOld, null, old))
    if (all.isNotEmpty() && all.size > have.size) add(Heap(Icons.Image, say.sweepAll, null, all))
}

/** La silueta de una tarjeta SD: una esquina cortada y las demás redondas. */
internal class Slab(private val cut: Dp, private val round: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val c = cut.toPx(); val r = round.toPx(); val w = size.width; val h = size.height; val k = r * .45f
        Outline.Generic(Path().apply {
            moveTo(r, 0f); lineTo(w - c - k, 0f); quadraticTo(w - c, 0f, w - c + k * .7f, k * .7f); lineTo(w - k * .7f, c - k * .7f); quadraticTo(w, c, w, c + k)
            lineTo(w, h - r); quadraticTo(w, h, w - r, h); lineTo(r, h); quadraticTo(0f, h, 0f, h - r); lineTo(0f, r); quadraticTo(0f, 0f, r, 0f); close()
        })
    }
}

/** Una tarjeta tumbada, llena hasta donde llega lo que se puede liberar. */
@Composable
fun FreeStrip(size: Long, files: Int, share: Float, modifier: Modifier = Modifier, go: () -> Unit) {
    val t = tones
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { seen = true }
    val level by animateFloatAsState(if (seen) share.coerceIn(0f, 1f) else 0f, tween(1100), label = "level")
    @Composable fun face(ink: Color, soft: Color, m: Modifier) = Row(
        m.drawBehind {
            // Los contactos, en el canto por el que entra en la cámara.
            val x = 14.dp.toPx(); val long = 15.dp.toPx(); val e = 4.5.dp.toPx(); val step = (this.size.height - 24.dp.toPx()) / 5
            for (i in 0..4) drawRoundRect(ink.copy(alpha = .4f), Offset(x, 12.dp.toPx() + step * (i + .5f) - e / 2), Size(long, e), CornerRadius(e / 2))
        }.heightIn(min = 68.dp).padding(start = 44.dp, end = 20.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            T(if (size > 0) say.freeSize(sizeText(size)) else say.freeUp, Type.head, ink, lines = 1)
            if (files > 0) T(say.freeNote(files), Type.small, soft, lines = 1)
        }
        Icon(Icons.Next, null, Modifier.size(20.dp), tint = soft)
    }
    Box(modifier.fillMaxWidth().graphicsLayer {}.clip(Slab(20.dp, 18.dp)).background(t.surface).press(go)) {
        face(t.ink, t.soft, Modifier)
        // La parte llena lleva su propio texto, en blanco: el borde pasa por en medio de las letras sin ensuciarlas.
        face(Color.White, Color.White.copy(alpha = .9f), Modifier.matchParentSize().clearAndSetSemantics {}.drawWithContent { clipRect(right = this.size.width * level) { drawRect(t.accent); this@drawWithContent.drawContent() } })
    }
}

/** La misma en pequeño, de pie y con lo que se libera escrito encima, para cuando aún queda algo que descargar. */
@Composable
fun FreeChip(size: Long, modifier: Modifier = Modifier, go: () -> Unit) {
    val t = tones
    Column(
        modifier.graphicsLayer {}.clip(Slab(13.dp, 11.dp)).background(t.raised).press(go, depth = .93f).semantics(mergeDescendants = true) { contentDescription = if (size > 0) say.freeSize(sizeText(size)) else say.freeUp }
            .heightIn(min = 56.dp).widthIn(min = 58.dp).padding(horizontal = 11.dp).padding(top = 8.dp, bottom = 7.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally,
    ) {
        Row(Modifier.align(Alignment.Start), Arrangement.spacedBy(4.dp)) { repeat(4) { Box(Modifier.size(4.dp, 12.dp).clip(RoundedCornerShape(2.dp)).background(t.ink.copy(alpha = .34f))) } }
        if (size > 0) T(sizeText(size), Type.num.copy(fontSize = 13.5.sp), t.ink, Modifier.clearAndSetSemantics {}.padding(top = 5.dp), lines = 1) else Icon(Icons.Trash, null, Modifier.padding(top = 3.dp).size(20.dp), tint = t.ink)
    }
}

/** Cuánto de la tarjeta se vacía con lo elegido. El nivel sube y baja al cambiar de montón. */
@Composable
private fun Gauge(freed: Long, total: Long) = Row(Modifier.padding(horizontal = 24.dp).padding(bottom = 14.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
    val t = tones
    val level by animateFloatAsState(if (total > 0) (freed / total.toFloat()).coerceIn(0f, 1f) else 0f, spring(.72f, 160f), label = "gauge")
    Box(Modifier.size(70.dp, 90.dp).clip(Slab(18.dp, 11.dp)).background(t.raised).drawBehind {
        val h = size.height * level.coerceIn(0f, 1f)
        drawRect(t.accent, Offset(0f, size.height - h), Size(size.width, h))
        val e = 6.dp.toPx(); val gap = 10.dp.toPx()
        for (i in 0..3) drawRoundRect(lerp(t.ink, Color.White, ((level - .8f) * 8).coerceIn(0f, 1f)).copy(alpha = .42f), Offset(10.dp.toPx() + i * gap, 10.dp.toPx()), Size(e, 19.dp.toPx()), CornerRadius(e / 2))
    })
    Column(Modifier.weight(1f)) {
        T(say.freeUp, Type.label, t.soft)
        T(sizeText(freed), Type.huge.copy(fontSize = 42.sp, lineHeight = 46.sp), lines = 1)
        if (total > 0) T(say.ofCard(sizeText(total)), Type.small, t.soft)
    }
}

@Composable
fun CleanSheet(hub: Hub, heaps: List<Heap>, close: () -> Unit) {
    val sweep by hub.sweeper.flow.collectAsStateWithLifecycle()
    val shut = { hub.sweeper.seen(); close() }
    Sheet(shut) {
        val now = sweep
        if (now != null) Sweeping(now, shut)
        else {
            val copies by produceState<Map<String, Copy>?>(null, heaps) { value = hub.sweeper.copies(heaps.flatMap { it.shots }.distinctBy { it.key }) }
            CleanCard(heaps, copies, remember { hub.shots.value.sumOf { it.size } }) { l, only, partner -> hub.sweeper.start(l, only, partner) }
        }
    }
}

@Composable
fun CleanCard(heaps: List<Heap>, copies: Map<String, Copy>?, total: Long, go: (List<Shot>, Boolean, Map<Shot, Shot>) -> Unit) = Column(Modifier.heightIn(max = 720.dp).verticalScroll(rememberScrollState())) {
    val t = tones
    var at by remember { mutableIntStateOf(0) }
    // Quien quita los RAW que tienen su JPG los quiere fuera estén o no en el móvil. Lo demás, solo si está copiado.
    val picks = remember { mutableStateMapOf<Boolean, Boolean>() }
    val lone = heaps.getOrNull(at)?.partner?.isEmpty() != false
    val only = picks[lone] ?: lone
    heaps.getOrNull(at)?.let { h -> Gauge(remember(h, copies, only) { h.shots.sumOf { if (only && copies?.get(it.key) == Copy.NONE) 0 else it.size } }, total) }
    for ((i, h) in heaps.withIndex()) HeapRow(h, i == at, Modifier.press({ at = i }, role = Role.RadioButton, depth = .99f))
    val heap = heaps.getOrNull(at) ?: return@Column
    val none = remember(heap, copies) { heap.shots.filter { copies?.get(it.key) == Copy.NONE } }
    val smaller = remember(heap, copies) { heap.shots.count { copies?.get(it.key) == Copy.SMALLER } }
    // Si están todas en el móvil no hay nada que decidir.
    AnimatedVisibility(copies != null && none.isNotEmpty()) { Box(Modifier.padding(top = 6.dp)) { SwitchRow(say.onlyCopied, say.onlyCopiedNote(none.size), only, Icons.Phone) { picks[lone] = it } } }
    val list = if (only) heap.shots - none.toSet() else heap.shots
    val lost = if (only) 0 else none.size
    val warning = when { copies == null -> say.checkingCopies; lost > 0 -> say.willBeLost(lost); smaller > 0 -> say.onlySmaller(smaller); list.isEmpty() -> say.nothingCopied; lone -> say.copiesStay; else -> say.jpegStays }
    T(warning, Type.small, if (lost > 0 || smaller > 0) t.accentInk else t.soft, Modifier.padding(horizontal = 24.dp).padding(top = 14.dp))
    T(say.recoverNote, Type.small, t.soft, Modifier.padding(horizontal = 24.dp).padding(top = 6.dp, bottom = 16.dp))
    Hold(if (list.isEmpty()) say.holdToDelete else say.holdToDelete + ", " + sizeText(list.sumOf { it.size }), copies != null && list.isNotEmpty(), Modifier.padding(horizontal = 16.dp)) { go(list, only, heap.partner) }
}

@Composable
private fun HeapRow(h: Heap, on: Boolean, modifier: Modifier = Modifier) {
    val t = tones
    Row(Modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) t.raised else t.surface).then(modifier).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(h.icon, null, Modifier.padding(end = 16.dp).size(24.dp), tint = if (on) t.accentInk else t.soft)
        Column(Modifier.weight(1f)) { T(h.title, Type.label); if (h.note != null) T(h.note, Type.small, t.soft, Modifier.padding(top = 1.dp)) }
        Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) { T(say.number(h.shots.size), Type.num); h.shots.sumOf { it.size }.let { if (it > 0) T(sizeText(it), Type.small, t.soft) } }
    }
}

/** Por Wi-Fi se ve lo que se podría liberar, pero la cámara solo deja hacerlo con el cable. */
@Composable
fun CableCard(heaps: List<Heap>, go: () -> Unit) = Column {
    T(say.cableToFree, Type.title, modifier = Modifier.padding(horizontal = 24.dp))
    T(say.cableToFreeNote, Type.body, tones.soft, Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 14.dp))
    for (h in heaps) HeapRow(h, false)
    Guide(say.menuUsb, modifier = Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 14.dp))
    Primary(say.connectCable, go, Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Cable)
}

/** Un botón que no se pulsa sin querer: hay que mantenerlo apretado hasta que se llena. */
@Composable
fun Hold(text: String, enabled: Boolean, modifier: Modifier = Modifier, done: () -> Unit) {
    val t = tones
    val tick = rememberTick()
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    val act by rememberUpdatedState(done)
    val can by rememberUpdatedState(enabled)
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(fill.value) { (fill.value * 8).toInt().let { if (it > step) tick(false); step = it } }
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (enabled) t.raised else t.line).drawBehind { drawRect(t.accent, size = Size(size.width * fill.value, size.height)) }
            .semantics { contentDescription = text; role = Role.Button; onLongClick { if (can) act(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    if (!can) return@awaitEachGesture
                    val run = scope.launch { fill.animateTo(1f, tween(((1 - fill.value) * 1500).toInt(), easing = LinearEasing)); tick(true); act(); fill.snapTo(0f) }
                    waitForUpOrCancellation()?.consume()
                    if (run.isActive) { run.cancel(); scope.launch { fill.animateTo(0f, tween(260)) } }
                }
            }.heightIn(min = 58.dp).padding(horizontal = 20.dp), Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val ink = if (!enabled) t.soft else if (fill.value > .5f) t.onAccent else t.ink
            Icon(Icons.Trash, null, Modifier.size(22.dp), tint = ink); Spacer(Modifier.width(10.dp)); T(text, Type.label, ink, lines = 1)
        }
    }
}

@Composable
fun Sweeping(s: Sweep, close: () -> Unit) = Column(Modifier.padding(bottom = 4.dp)) {
    val t = tones
    val over = s.state == Sweep.State.DONE
    T(when { !over && s.state == Sweep.State.CHECKING -> say.checkingCopies; !over -> say.deleting; s.gone > 0 -> say.freed(sizeText(s.freed)); else -> say.nothingDeletedTitle }, Type.title, modifier = Modifier.padding(horizontal = 24.dp))
    T(
        when { !over && s.state == Sweep.State.CHECKING -> say.of(s.checked, s.total); !over -> say.doNotUnplug; s.gone > 0 -> say.filesDeleted(s.gone); else -> "" }, Type.body, t.soft, Modifier.padding(horizontal = 24.dp).padding(top = 6.dp),
    )
    if (over && s.kept > 0) T(say.keptBecause(s.kept), Type.small, t.soft, Modifier.padding(horizontal = 24.dp).padding(top = 6.dp))
    if (over && s.alone > 0) T(say.keptAlone(s.alone), Type.small, t.soft, Modifier.padding(horizontal = 24.dp).padding(top = 6.dp))
    if (over && s.error != null) T(s.error, Type.small, t.accentInk, Modifier.padding(horizontal = 24.dp).padding(top = 6.dp))
    Spacer(Modifier.height(20.dp))
    if (!over) Barrel(if (s.state == Sweep.State.CHECKING) s.checked / s.total.coerceAtLeast(1).toFloat() else s.fraction) else Primary(say.done, close, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
}

// Reunir las que ya estaban en el móvil.

@Composable
fun GatherSheet(hub: Hub, close: () -> Unit, show: () -> Unit) {
    val state by hub.gatherer.flow.collectAsStateWithLifecycle()
    var asked by remember { mutableIntStateOf(0) }
    val shut = { hub.gatherer.close(); close() }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) hub.gatherer.look() else shut() }
    val launcher = remember { arrayOfNulls<(Int) -> Unit>(1) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) { asked += Gatherer.BATCH; launcher[0]?.invoke(asked) }
    }
    // Más de dos mil van en varias preguntas; al aceptar la última, se mueven.
    launcher[0] = { from -> hub.gatherer.permission(from)?.let { consent.launch(IntentSenderRequest.Builder(it).build()) } ?: hub.gatherer.move() }
    LaunchedEffect(Unit) {
        allow.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
    }
    Sheet(shut) { GatherCard(state, hub.prefs.now.folderLabel, { asked = 0; launcher[0]?.invoke(0) }, shut) { shut(); show() } }
}

@Composable
fun GatherCard(s: Gathering?, folder: String, move: () -> Unit, close: () -> Unit, show: () -> Unit) = Column(Modifier.padding(horizontal = 16.dp)) {
    val t = tones
    @Composable fun words(title: String, note: String?) { T(title, Type.title, modifier = Modifier.padding(horizontal = 8.dp)); if (note != null) T(note, Type.body, t.soft, Modifier.padding(horizontal = 8.dp).padding(top = 8.dp)) }
    when (s) {
        null, is Gathering.Looking -> { words(say.gatherLooking, say.gatherLookingNote); Spacer(Modifier.height(20.dp)); ReadingBar((s as? Gathering.Looking)?.let { app.alphareimagined.Count(it.done, it.total) }, Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) }
        is Gathering.Found -> {
            val h = s.haul
            // Las editadas, aparte y con el nombre de quien las editó: no son copias de las otras.
            @Composable fun edits(m: Modifier) { if (h.edited.isNotEmpty()) Column(m.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.raised).padding(vertical = 8.dp)) {
                for ((who, n) in h.edited.take(4)) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Pencil, null, Modifier.padding(end = 12.dp).size(20.dp), tint = t.soft); T(say.gatherEdited(who), Type.chip, modifier = Modifier.weight(1f), lines = 1); T(say.number(n), Type.num, t.soft) }
                T(say.gatherEditedNote, Type.small, t.soft, Modifier.padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 8.dp))
            } }
            if (h.strays.isEmpty()) { words(say.gatherNone, if (h.twins > 0) say.gatherTwins(h.twins) else say.gatherNoneNote(folder)); edits(Modifier.padding(top = 16.dp)); Primary(say.done, close, Modifier.fillMaxWidth().padding(top = 20.dp)); return@Column }
            words(say.gatherFound(h.strays.size), say.gatherFoundNote(folder))
            Column(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.raised).padding(vertical = 8.dp)) {
                for ((path, n) in h.folders.take(5)) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Folder, null, Modifier.padding(end = 12.dp).size(20.dp), tint = t.soft); T(path.ifEmpty { "/" }, Type.chip, modifier = Modifier.weight(1f), lines = 1); T(say.number(n), Type.num, t.soft) }
                if (h.folders.size > 5) T(say.gatherMore(h.folders.size - 5), Type.small, t.soft, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            edits(Modifier.padding(top = 8.dp))
            if (h.twins > 0) T(say.gatherTwins(h.twins), Type.small, t.soft, Modifier.padding(horizontal = 8.dp).padding(top = 12.dp))
            Row(Modifier.padding(top = 20.dp), Arrangement.spacedBy(8.dp)) { Quiet(say.cancel, close, Modifier.weight(1f)); Primary(say.gatherMove, move, Modifier.weight(1f)) }
        }
        is Gathering.Moving -> { words(say.gatherMoving, say.of(s.done, s.total)); Spacer(Modifier.height(20.dp)); ReadingBar(app.alphareimagined.Count(s.done, s.total), Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) }
        is Gathering.Done -> {
            words(if (s.moved > 0) say.gatherDone(s.moved) else say.gatherFailed, if (s.failed > 0) say.gatherSomeFailed(s.failed) else say.gatherDoneNote)
            Row(Modifier.padding(top = 20.dp), Arrangement.spacedBy(8.dp)) { Quiet(say.albums, show, Modifier.weight(1f)); Primary(say.done, close, Modifier.weight(1f)) }
        }
        is Gathering.Failed -> { words(say.gatherFailed, s.why); Primary(say.done, close, Modifier.fillMaxWidth().padding(top = 20.dp)) }
    }
}
