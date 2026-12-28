package app.alphareimagined.ui

import android.Manifest
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Size as Pixels
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import app.alphareimagined.core.dayTitle
import app.alphareimagined.data.Ledger
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Chores
import app.alphareimagined.Count
import app.alphareimagined.Gatherer
import app.alphareimagined.Hub
import app.alphareimagined.Tidying
import app.alphareimagined.core.Cell
import app.alphareimagined.core.Held
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Plan
import app.alphareimagined.core.Strip
import app.alphareimagined.core.momentTitle
import app.alphareimagined.core.say
import app.alphareimagined.data.Aside
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cómo enseñar una foto: en pequeño, por su dirección, o de cerca. */
class Prints(val small: suspend (String) -> Bitmap?, val large: suspend (Held) -> Bitmap?)

@Composable
fun TidyScreen(hub: Hub, back: () -> Unit, openAside: () -> Unit) {
    val state by hub.tidier.flow.collectAsStateWithLifecycle()
    val leave = { hub.tidier.close(); back() }
    BackHandler { leave() }
    // Sin permiso se ven solo las que puso ahí la app, que son casi todas.
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { hub.tidier.start() }
    LaunchedEffect(Unit) {
        if (hub.tidier.flow.value == null) allow.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
    }
    // Android pregunta por lo que no puso ahí la app, de dos mil en dos mil. Al aceptar lo último, se empieza.
    val ask = remember { arrayOfNulls<(Chores, Int) -> Unit>(1) }
    var wait by remember { mutableStateOf<Pair<Chores, Int>?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val w = wait; wait = null
        if (w != null && r.resultCode == android.app.Activity.RESULT_OK) ask[0]?.invoke(w.first, w.second + Gatherer.BATCH)
    }
    ask[0] = { c, from -> val i = hub.tidier.permission(c, from); if (i == null) hub.tidier.go(c) else { wait = c to from; consent.launch(IntentSenderRequest.Builder(i).build()) } }
    val cr = androidx.compose.ui.platform.LocalContext.current.contentResolver
    val prints = remember {
        Prints(
            { u -> withContext(Dispatchers.IO) { runCatching { cr.loadThumbnail(Uri.parse(u), Pixels(420, 420), null) }.getOrNull() } },
            { h -> withContext(Dispatchers.IO) { hub.images.pictureOf(h.shot.kind, 2400) { hub.saver.read(h.uri) } } },
        )
    }
    TidyView(state, prints, leave, openAside) { ask[0]?.invoke(it, 0) }
}

@Composable
fun TidyView(state: Tidying?, prints: Prints, back: () -> Unit, openAside: () -> Unit, go: (Chores) -> Unit) {
    val t = tones
    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding()) {
        TopBar(say.tidy, back)
        when (state) {
            null -> {}
            is Tidying.Found -> if (state.plan.empty) Verdict(say.tidyNone, listOfNotNull(say.tidyNoneNote(state.plan.seen), state.past.firstOrNull()?.let { say.tidyFresh(state.fresh, dateOf(it.at)) }), null, back, state.past) else Review(state, prints, go)
            is Tidying.Looking -> Busy(when (state.step) { Tidying.Step.READ -> say.tidyReading; Tidying.Step.MATCH -> say.tidyMatching; Tidying.Step.SEE -> say.tidySeeing; Tidying.Step.COMPARE -> say.tidyComparing }, say.tidyLookingNote) { ReadingBar(Count(state.done, state.total), Modifier.padding(horizontal = 24.dp)) }
            is Tidying.Working -> Busy(say.tidying, say.tidyingNote) { Barrel(state.done / state.total.coerceAtLeast(1).toFloat()) }
            is Tidying.Done -> Verdict(
                if (state.dropped + state.aside == 0) say.tidyFailed else if (state.freed > 0) say.tidied(sizeText(state.freed)) else say.tidyNone,
                listOfNotNull(say.tidiedAside(state.aside).takeIf { state.aside > 0 }, say.tidiedTwins(state.dropped).takeIf { state.dropped > 0 }, say.tidyLeft(state.left).takeIf { state.left > 0 }, state.error), openAside.takeIf { state.aside > 0 }, back)
            is Tidying.Failed -> Verdict(say.tidyFailed, listOf(state.why), null, back)
        }
    }
}

/** Tarda un instante en asomar: cuando ya está todo mirado, se pasa directamente al resultado. */
@Composable
private fun Busy(title: String, note: String, content: @Composable () -> Unit) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(350); late = true }
    val shown by animateFloatAsState(if (late) 1f else 0f, tween(200), label = "busy")
    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 60.dp).graphicsLayer { alpha = shown }, Arrangement.Center) {
        T(title, Type.title, modifier = Modifier.padding(horizontal = 24.dp))
        T(note, Type.body, tones.soft, Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 26.dp))
        content()
    }
}

@Composable
private fun Verdict(title: String, notes: List<String>, open: (() -> Unit)?, back: () -> Unit, past: List<Ledger.Tidied> = emptyList()) = Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 14.dp), Arrangement.Bottom) {
    T(title, Type.huge.copy(fontSize = 44.sp, lineHeight = 46.sp), modifier = Modifier.padding(horizontal = 8.dp))
    Column(Modifier.padding(horizontal = 8.dp).padding(top = 12.dp, bottom = 26.dp), Arrangement.spacedBy(4.dp)) { for (n in notes) T(n, Type.body, tones.soft) }
    if (past.isNotEmpty()) Past(past)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (open != null) Quiet(say.aside, open, Modifier.weight(1f))
        Primary(say.done, back, Modifier.weight(1f))
    }
}

private fun dateOf(at: Long) = dayTitle(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()).replaceFirstChar { if (say === app.alphareimagined.core.Spanish) it.lowercaseChar() else it }

/** El registro: cuándo se ordenó y qué salió de ahí. */
@Composable
private fun Past(l: List<Ledger.Tidied>) = Column(Modifier.padding(bottom = 16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tones.surface).padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
    T(say.tidyPast, Type.small, tones.soft)
    for (p in l.take(4)) Column { T(momentTitle(p.at), Type.label, lines = 1); T(say.tidyPastNote(sizeText(p.freed), p.aside, p.dropped), Type.small, tones.soft) }
}

/** Lo encontrado, en resumen: cuánto se gana y con qué. Las series se miran aparte, y solo si se quiere. */
@Composable
private fun Review(found: Tidying.Found, prints: Prints, go: (Chores) -> Unit) {
    val t = tones; val plan = found.plan; val ratio = found.ratio
    var twins by remember(plan) { mutableStateOf(true) }
    var keep by remember(plan) { mutableStateOf(plan.strips.flatMapTo(HashSet()) { it.keep } as Set<String>) }
    var small by remember { mutableStateOf(true) }
    var raws by remember { mutableStateOf(true) }
    var culling by remember { mutableStateOf(false) }
    val away = remember(plan, keep) { plan.strips.flatMap { s -> s.frames.filter { it.id !in keep } } }
    val spare = remember(plan) { plan.twins.sumOf { w -> w.spare.sumOf { it.shot.size } } }
    // Los RAW de las que se apartan con su JPG. Uno suelto siempre se guarda.
    val dead = remember(away) { away.filter { c -> c.files.any { it.shot.kind == Kind.JPEG } }.sumOf { c -> c.files.filter { it.shot.kind == Kind.RAW }.sumOf { it.shot.size } } }
    val jpg = remember(away) { away.sumOf { c -> c.files.filter { it.shot.kind == Kind.JPEG }.sumOf { it.shot.size } } }
    val moved = remember(away) { away.sumOf { it.size } }
    val zip = ((if (small) jpg * ratio.toDouble() else jpg.toDouble()) + (moved - jpg - if (raws) 0 else dead) * RAW).toLong()
    val free = (if (twins) spare else 0) + moved - zip
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 22.dp).padding(top = 10.dp, bottom = 20.dp)) {
                T(sizeText(free), Type.huge, lines = 1)
                T(say.tidyFrees, Type.head, t.soft, Modifier.padding(top = 2.dp))
                found.past.firstOrNull()?.let { T(say.tidyFresh(found.fresh, dateOf(it.at)), Type.small, t.soft, Modifier.padding(top = 8.dp)) }
            }
            if (plan.strips.isNotEmpty()) Panel {
                Row(Modifier.fillMaxWidth().press({ culling = true }, depth = .985f).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pile(plan.strips, prints)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) { T(say.tidySeries(plan.strips.size), Type.label); T(say.tidySplit(plan.strips.sumOf { s -> s.frames.count { it.id in keep } }, away.size), Type.small, t.soft, Modifier.padding(top = 1.dp)) }
                    Icon(Icons.Next, null, Modifier.size(20.dp), tint = t.soft)
                }
            }
            if (plan.twins.isNotEmpty()) Panel { SwitchRow(say.tidyTwins(plan.twins.sumOf { it.spare.size }), say.tidyTwinsNote + " " + sizeText(spare) + ".", twins, Icons.Pair) { twins = it } }
            if (away.isNotEmpty()) Panel {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Lead(Icons.Zip); T(say.tidyRest, Type.label) }
                    Box(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(18.dp)).background(t.bg)) { Segments(listOf(Triple(true, say.packSmall, null), Triple(false, say.packWhole, null)), small, { small = it }) }
                    T(if (small) say.packSmallNote(((1 - ratio) * 100).toInt().coerceIn(1, 99)) else say.packWholeNote, Type.small, t.soft, Modifier.padding(top = 12.dp))
                }
                if (dead > 0) SwitchRow(say.packRaw, if (raws) say.packRawKept(sizeText(dead)) else say.packRawLost(sizeText(dead)), raws, Icons.Image) { raws = it }
            }
            T(say.tidyUntouched, Type.small, t.soft, Modifier.padding(horizontal = 22.dp).padding(top = 10.dp, bottom = 20.dp))
        }
        Row(Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                T(say.freeSize(sizeText(free)), Type.label, lines = 1)
                T(if (zip > 0) say.zipWill(sizeText(zip)) else say.nothingToZip, Type.small, t.soft, lines = 1)
            }
            Primary(say.tidyGo, { go(Chores(if (twins) plan.twins else emptyList(), away, small, raws, plan.strips.map { s -> s.frames.mapNotNullTo(HashSet()) { c -> c.id.takeIf { it in keep } } })) }, enabled = away.isNotEmpty() || (twins && plan.twins.isNotEmpty()))
        }
    }
    if (culling) Dialog({ culling = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { AlphaTheme(true) { Culling(plan.strips, keep, prints, { culling = false }) { keep = it } } }
}

/** Tres de las que se quedan, en un montón. */
@Composable
private fun Pile(l: List<Strip>, prints: Prints) {
    val t = tones; val some = remember(l) { l.take(3).map { s -> s.keep.firstOrNull() ?: s.frames.first().id } }
    Box(Modifier.size(width = (46 + 13 * (some.size - 1)).dp, height = 46.dp)) {
        for (i in some.indices.reversed()) Box(Modifier.offset(x = (13 * i).dp).padding(vertical = (3 * i).dp).size(46.dp, (46 - 6 * i).dp).clip(RoundedCornerShape(10.dp)).background(t.surface).padding(end = 2.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black)) { Print(some[i], prints, Modifier.graphicsLayer { alpha = 1f - .28f * i }, ContentScale.Crop) }
    }
}

/** Las series, de una en una: la foto en grande, sus hermanas debajo y quién se queda. */
@Composable
fun Culling(l: List<Strip>, keep: Set<String>, prints: Prints, close: () -> Unit, set: (Set<String>) -> Unit) {
    val t = tones; val pager = rememberPagerState { l.size }; val scope = rememberCoroutineScope(); val tick = rememberTick()
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        val s = l[pager.currentPage]; val all = s.frames.all { it.id in keep }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Close, say.close, close)
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) { T(say.of(pager.currentPage + 1, l.size), Type.label, lines = 1); T(momentTitle(s.at), Type.small, t.soft, lines = 1) }
            Chip(if (all) say.keepBest else say.keepAll, false, { tick(!all); set(if (all) keep - s.frames.map { it.id }.toSet() + s.keep else keep + s.frames.map { it.id }) })
        }
        HorizontalPager(pager, Modifier.weight(1f), key = { l[it].frames.first().id }, pageSpacing = 18.dp) { p ->
            val own = l[p]; var i by remember(own) { mutableIntStateOf(own.frames.indexOfFirst { it.id in keep }.coerceAtLeast(0)) }
            val c = own.frames[i]; val on = c.id in keep
            fun turn() { tick(!on); set(if (on) keep - c.id else keep + c.id) }
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    val small by produceState<Bitmap?>(null, c.id) { value = prints.small(c.id) }
                    val large by produceState<Bitmap?>(null, c.id, p == pager.settledPage) { value = null; if (p == pager.settledPage) value = prints.large(c.cover) }
                    (large ?: small)?.let { Image(remember(it) { it.asImageBitmap() }, c.cover.shot.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
                T(say.tidyStay(own.frames.count { it.id in keep }, own.frames.size), Type.small, t.soft, Modifier.padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 6.dp), lines = 1)
                LazyRow(Modifier.fillMaxWidth().background(Base)) {
                    item { Edge() }
                    itemsIndexed(own.frames, { _, x -> x.id }) { k, x -> Shown(x, k, x.id in keep, k == i, prints) { if (k == i) turn() else i = k } }
                    item { Edge() }
                }
                Row(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) {
                    Quiet(if (on) say.stays else say.toZip, ::turn, Modifier.weight(1f), if (on) Icons.Check else Icons.Zip)
                    Primary(if (p == l.lastIndex) say.done else say.nextSeries, { if (p == l.lastIndex) close() else scope.launch { pager.animateScrollToPage(p + 1) } }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) = Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tones.surface).padding(vertical = 4.dp)) { content() }

/** El negro cálido de la película, igual de día que de noche. */
internal val Base = Color(0xFF171310)
private val Hole = Color(0xFF3A332D)
/** Lo que queda de un RAW de Sony tras el .zip. */
private const val RAW = .97
/** Lo que mide una foto en la tira. */
private val WIDE = 128.dp

/** El acceso, en los álbumes: un trozo de la misma película. Debajo, lo que ya se apartó. */
@Composable
fun TidyStrip(aside: Int, size: Long, tidy: () -> Unit, open: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val t = tones
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Base).press(tidy).drawBehind { val n = 22; holes(6.dp.toPx(), n); holes(this.size.height - 12.dp.toPx(), n) }.padding(horizontal = 16.dp).padding(top = 25.dp, bottom = 25.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) { T(say.tidy, Type.head, Color.White, lines = 1); T(say.tidyNote, Type.small, Color.White.copy(alpha = .72f), Modifier.padding(top = 1.dp)) }
        Icon(Icons.Next, null, Modifier.size(20.dp), tint = Color.White.copy(alpha = .72f))
    }
    if (aside > 0) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.surface).press(open).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Lead(Icons.Zip); T(say.aside, Type.label, modifier = Modifier.weight(1f)); T(say.asideNote(say.files(aside), sizeText(size)), Type.small, t.soft, Modifier.padding(end = 8.dp)); Icon(Icons.Next, null, Modifier.size(18.dp), tint = t.soft)
    }
}

@Composable
private fun Edge() = Spacer(Modifier.width(WIDE / 11).height(26.dp + (WIDE - 8.dp) / 1.5f + 18.dp).drawBehind { rails(1) })

private fun DrawScope.rails(n: Int) { holes(15.dp.toPx(), n); holes(size.height - 13.dp.toPx(), n) }

/** Un fotograma de la tira. Los agujeros se pintan con cada uno para que la película se deslice entera. */
@Composable
private fun Shown(c: Cell, i: Int, on: Boolean, now: Boolean, prints: Prints, tap: () -> Unit) {
    val lit by animateFloatAsState(if (on) 1f else .42f, tween(240), label = "lit")
    Column(Modifier.width(WIDE).focused(on, 26.dp, 18.dp, 4.dp).clickable(onClick = tap).semantics(mergeDescendants = true) { selected = on; contentDescription = c.cover.shot.name + ", " + if (on) say.stays else say.toZip }.drawBehind { rails(11) }) {
        Row(Modifier.fillMaxWidth().height(26.dp).padding(start = 8.dp, top = 1.dp, end = 8.dp)) {
            val edge = Type.num.copy(fontSize = 9.5.sp, lineHeight = 12.sp); val ink = if (now) Color.White else Color(0xFFFF8A55)
            T("${i + 1}", edge, ink); Spacer(Modifier.weight(1f)); T(c.cover.shot.name.substringBeforeLast('.') + if (c.files.size > 1) " +RAW" else "", edge, ink.copy(alpha = if (now) 1f else .75f), lines = 1)
        }
        Box(Modifier.padding(horizontal = 4.dp).fillMaxWidth().aspectRatio(1.5f).clip(RoundedCornerShape(3.dp)).background(Color.Black)) {
            Print(c.id, prints, Modifier.graphicsLayer { alpha = lit }, ContentScale.Fit)
            if (c.starred) Icon(Icons.Heart, null, Modifier.align(Alignment.BottomCenter).padding(5.dp).size(15.dp), tint = Color.White)
        }
        Spacer(Modifier.height(18.dp))
    }
}

internal fun DrawScope.holes(y: Float, n: Int) { val step = size.width / n; val w = step * .56f; for (k in 0 until n) drawRoundRect(Hole, Offset(step * k + (step - w) / 2, y), Size(w, 6.dp.toPx()), CornerRadius(1.6.dp.toPx())) }

@Composable
private fun Print(id: String, prints: Prints, modifier: Modifier, scale: ContentScale) {
    val b by produceState<Bitmap?>(null, id) { value = prints.small(id) }
    b?.let { Image(remember(it) { it.asImageBitmap() }, null, modifier.fillMaxSize(), contentScale = scale) }
}

/** La serie a pantalla completa, para decidir mirando. */
@Composable
private fun Loupe(l: List<Held>, start: Int, prints: Prints, close: () -> Unit, foot: @Composable (Int) -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    AlphaTheme(true) {
        val pager = rememberPagerState(start) { l.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, key = { l[it].uri }, pageSpacing = 18.dp) { i ->
                val small by produceState<Bitmap?>(null, i) { value = prints.small(l[i].uri) }
                val large by produceState<Bitmap?>(null, i, i == pager.settledPage) { if (value == null && i == pager.settledPage) value = prints.large(l[i]) }
                Box(Modifier.fillMaxSize(), Alignment.Center) { (large ?: small)?.let { Image(remember(it) { it.asImageBitmap() }, l[i].shot.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
            }
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Close, say.close, close); Spacer(Modifier.weight(1f)); T(say.of(pager.currentPage + 1, l.size), Type.num, modifier = Modifier.padding(end = 14.dp))
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(12.dp)) {
                l.getOrNull(pager.currentPage)?.let { T(it.shot.name + ", " + sizeText(it.shot.size), Type.small, Color.White.copy(alpha = .75f), Modifier.padding(start = 4.dp)) }
                foot(pager.currentPage)
            }
        }
    }
}

// Las apartadas

@Composable
fun AsideScreen(hub: Hub, back: () -> Unit) {
    val items by hub.attic.items.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var told by remember { mutableStateOf<String?>(null) }
    val cr = androidx.compose.ui.platform.LocalContext.current.contentResolver
    fun work(what: String, job: suspend () -> String?) { if (busy == null) { busy = what; told = null; hub.scope.launch { told = job(); busy = null } } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u ->
        if (u != null) work(say.exporting) { withContext(Dispatchers.IO) { runCatching { cr.openOutputStream(u, "w")!!.use(hub.attic::export) }.fold({ say.exported }, { say.exportFailed }) } }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { hub.attic.load() } }
    val prints = remember {
        fun find(name: String) = hub.attic.items.value.firstOrNull { it.name == name }
        Prints(
            { n -> withContext(Dispatchers.IO) { find(n)?.let { a -> hub.images.pictureOf(a.shot.kind, 360) { hub.attic.read(n) } } } },
            { h -> withContext(Dispatchers.IO) { hub.images.pictureOf(h.shot.kind, 2400) { hub.attic.read(h.uri) } } },
        )
    }
    AsideView(items, remember(items) { hub.attic.length }, prints, busy, told, back, { export.launch("Alpha Reimagined.zip") }, { l -> work(say.restoring) { hub.tidier.restore(l).let { if (it > 0) say.restored(it) else say.restoreFailed } } }) { l -> scope.launch { hub.tidier.forget(l) } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AsideView(items: List<Aside>, size: Long, prints: Prints, busy: String?, told: String?, back: () -> Unit, export: () -> Unit, restore: (List<String>) -> Unit, delete: (List<String>) -> Unit) {
    val t = tones
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sure by remember { mutableStateOf(false) }
    var near by remember { mutableStateOf<Int?>(null) }
    val chosen = remember(picked, items) { items.filter { it.name in picked } }
    val list = remember(items) { items.sortedByDescending { it.shot.takenAt } }
    BackHandler { if (picked.isNotEmpty()) picked = emptySet() else back() }
    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding()) {
        TopBar(say.aside, back)
        if (items.isEmpty()) Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Icon(Icons.Zip, null, Modifier.size(44.dp), tint = t.soft)
            T(say.asideEmpty, Type.head, modifier = Modifier.padding(top = 16.dp)); T(told ?: say.asideEmptyNote, Type.body.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), t.soft, Modifier.padding(top = 6.dp))
        } else Box(Modifier.weight(1f)) {
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 3.dp, end = 3.dp, bottom = 120.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(horizontal = 19.dp).padding(top = 8.dp, bottom = 18.dp)) {
                        T(say.asideNote(say.files(items.size), sizeText(size)), Type.title)
                        T(say.asideWhere, Type.small, t.soft, Modifier.padding(top = 6.dp, bottom = 14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(say.selectAll, picked.size == items.size, { picked = if (picked.size == items.size) emptySet() else items.mapTo(HashSet()) { it.name } })
                            Chip(say.exportZip, false, export, icon = Icons.Zip)
                        }
                    }
                }
                items(list, { it.name }) { a ->
                    val on = a.name in picked
                    val inset by animateFloatAsState(if (on) 9f else 0f, label = "inset")
                    Box(Modifier.aspectRatio(1f).background(if (on) t.accent.copy(alpha = .28f) else t.surface).combinedClickable(onLongClickLabel = say.magnify, onLongClick = { near = list.indexOf(a) }) { picked = if (on) picked - a.name else picked + a.name }
                        .semantics(mergeDescendants = true) { selected = on; contentDescription = a.file }) {
                        Box(Modifier.fillMaxSize().padding(inset.dp).clip(RoundedCornerShape((inset / 1.5f).dp))) { Print(a.name, prints, Modifier, ContentScale.Crop); if (a.shot.kind == Kind.RAW) T("RAW", Type.num.copy(fontSize = 11.sp, lineHeight = 14.sp), Color.White, Modifier.align(Alignment.BottomStart).padding(5.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = .55f)).padding(horizontal = 5.dp, vertical = 1.dp)) }
                        if (on) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(RoundedCornerShape(11.dp)).background(t.accent), Alignment.Center) { Icon(Icons.Check, null, Modifier.size(15.dp), tint = t.onAccent) }
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
                AnimatedVisibility(busy != null || told != null || chosen.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (busy != null || chosen.isEmpty()) { if (busy != null) AlphaLoader(Modifier.padding(start = 12.dp).size(26.dp)); T(busy ?: told.orEmpty(), Type.label, modifier = Modifier.padding(horizontal = 14.dp, vertical = 17.dp)) }
                        else {
                            IconBtn(Icons.Close, say.clearSelection, { picked = emptySet() })
                            Column(Modifier.weight(1f)) { T(say.picked(chosen.size), Type.label, lines = 1); T(sizeText(chosen.sumOf { it.size }), Type.small, t.soft) }
                            IconBtn(Icons.Trash, say.delete, { sure = true }, Modifier.padding(end = 4.dp))
                            Primary(say.restore, { restore(chosen.map { it.name }); picked = emptySet() })
                        }
                    }
                }
            }
        }
    }
    if (sure) Ask(Icons.Trash, say.deleteAside(chosen.size), say.deleteAsideNote, say.delete, { sure = false }) { delete(chosen.map { it.name }); picked = emptySet() }
    near?.let { i -> Loupe(list.map { Held(it.name, it.shot.copy(size = it.size)) }, i, prints, { near = null }) { n -> list.getOrNull(n)?.let { a -> Quiet(say.restore, { near = null; restore(listOf(a.name)) }, Modifier.fillMaxWidth()) } } }
}
