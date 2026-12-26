package app.alphareimagined.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Copy
import app.alphareimagined.Gatherer
import app.alphareimagined.Gathering
import app.alphareimagined.Hub
import app.alphareimagined.Sweep
import app.alphareimagined.core.Shot
import app.alphareimagined.core.say
import kotlinx.coroutines.launch

/** Un montón de fotos que se puede borrar de una vez. */
class Heap(val icon: ImageVector, val title: String, val note: String?, val shots: List<Shot>)

/**
 * Los montones que se ofrecen: lo elegido, lo que ya está en el móvil, las casi iguales menos la más nítida de cada serie,
 * la carpeta abierta y lo antiguo.
 */
internal fun heaps(chosen: List<Shot>, folder: Pair<String, List<Shot>>?, all: List<Shot>, saved: Set<String>, spare: List<Shot>): List<Heap> = buildList {
    if (chosen.isNotEmpty()) add(Heap(Icons.Check, say.sweepChosen, null, chosen))
    if (folder != null && folder.second.isNotEmpty()) add(Heap(Icons.Folder, folder.first, null, folder.second))
    if (spare.isNotEmpty()) add(Heap(Icons.Alike, say.sweepAlike, say.sweepAlikeNote, spare))
    val have = all.filter { it.key in saved }
    if (have.isNotEmpty()) add(Heap(Icons.Phone, say.sweepCopied, null, have))
    val limit = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
    val old = all.filter { it.takenAt in 1 until limit }
    if (old.isNotEmpty() && old.size < all.size) add(Heap(Icons.Clock, say.sweepOld, null, old))
    if (all.isNotEmpty() && all.size > have.size) add(Heap(Icons.Image, say.sweepAll, null, all))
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
            CleanCard(heaps, copies) { l, only -> hub.sweeper.start(l, only) }
        }
    }
}

@Composable
fun CleanCard(heaps: List<Heap>, copies: Map<String, Copy>?, go: (List<Shot>, Boolean) -> Unit) = Column(Modifier.heightIn(max = 720.dp).verticalScroll(rememberScrollState())) {
    val t = tones
    var at by remember { mutableIntStateOf(0) }
    var only by remember { mutableStateOf(true) }
    T(say.freeUp, Type.title, modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp))
    for ((i, h) in heaps.withIndex()) Row(
        Modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (i == at) t.raised else t.surface).press({ at = i }, role = Role.RadioButton, depth = .99f).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(h.icon, null, Modifier.padding(end = 16.dp).size(24.dp), tint = if (i == at) t.accentInk else t.soft)
        Column(Modifier.weight(1f)) { T(h.title, Type.label); if (h.note != null) T(h.note, Type.small, t.soft, Modifier.padding(top = 1.dp)) }
        Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) { T(say.number(h.shots.size), Type.num); T(sizeText(h.shots.sumOf { it.size }), Type.small, t.soft) }
    }
    val heap = heaps.getOrNull(at) ?: return@Column
    val none = remember(heap, copies) { heap.shots.filter { copies?.get(it.key) == Copy.NONE } }
    val smaller = remember(heap, copies) { heap.shots.count { copies?.get(it.key) == Copy.SMALLER } }
    // Si están todas en el móvil no hay nada que decidir.
    AnimatedVisibility(copies != null && none.isNotEmpty()) { Box(Modifier.padding(top = 6.dp)) { SwitchRow(say.onlyCopied, say.onlyCopiedNote(none.size), only, Icons.Phone) { only = it } } }
    val list = if (only) heap.shots - none.toSet() else heap.shots
    val lost = if (only) 0 else none.size
    val warning = when { copies == null -> say.checkingCopies; lost > 0 -> say.willBeLost(lost); smaller > 0 -> say.onlySmaller(smaller); list.isEmpty() -> say.nothingCopied; else -> say.copiesStay }
    T(warning, Type.small, if (lost > 0 || smaller > 0) t.accentInk else t.soft, Modifier.padding(horizontal = 24.dp).padding(top = 14.dp))
    T(say.recoverNote, Type.small, t.soft, Modifier.padding(horizontal = 24.dp).padding(top = 6.dp, bottom = 16.dp))
    Hold(if (list.isEmpty()) say.holdToDelete else say.holdToDelete + ", " + sizeText(list.sumOf { it.size }), copies != null && list.isNotEmpty(), Modifier.padding(horizontal = 16.dp)) { go(list, only) }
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
            if (h.strays.isEmpty()) { words(say.gatherNone, if (h.twins > 0) say.gatherTwins(h.twins) else say.gatherNoneNote(folder)); Primary(say.done, close, Modifier.fillMaxWidth().padding(top = 20.dp)); return@Column }
            words(say.gatherFound(h.strays.size), say.gatherFoundNote(folder))
            Column(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.raised).padding(vertical = 8.dp)) {
                for ((path, n) in h.folders.take(5)) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Folder, null, Modifier.padding(end = 12.dp).size(20.dp), tint = t.soft); T(path.ifEmpty { "/" }, Type.chip, modifier = Modifier.weight(1f), lines = 1); T(say.number(n), Type.num, t.soft) }
                if (h.folders.size > 5) T(say.gatherMore(h.folders.size - 5), Type.small, t.soft, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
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
