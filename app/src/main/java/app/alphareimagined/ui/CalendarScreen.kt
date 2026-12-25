package app.alphareimagined.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.core.Shelves
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Tally
import app.alphareimagined.core.dayTitle
import app.alphareimagined.core.monthName
import app.alphareimagined.core.monthTitle
import app.alphareimagined.core.say
import app.alphareimagined.core.sum
import app.alphareimagined.core.tally
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

enum class CalView { DAYS, MONTHS, YEARS, ACTIVITY }

/** Vista y selección del calendario. Sobrevive a entrar y salir. */
@Stable
class CalendarState(view: CalView = CalView.DAYS) {
    var view by mutableStateOf(view)
    var picked by mutableStateOf<Set<LocalDate>>(emptySet())
    /** Mes o año al que saltar cuando se entra desde una vista más amplia. */
    var goal by mutableStateOf<YearMonth?>(null)
    val days = LazyListState()
    val months = LazyListState()
    val years = LazyListState()
}

/** Colores de cada estado: los mismos en las casillas y en la leyenda. */
internal class StateColors(t: Tones) {
    val all = t.accent
    val some = if (t.dark) Color(0xFF606367) else Color(0xFFA9ABAE)
    val none = if (t.dark) Color(0xFFECECED) else Color.White
    fun fill(s: Tally.State) = when (s) { Tally.State.ALL -> all; Tally.State.SOME -> some; Tally.State.NONE -> none }
    private val onAll = t.onAccent
    private val onSome = if (t.dark) Color.White else Color(0xFF131314)
    fun ink(s: Tally.State) = when (s) { Tally.State.ALL -> onAll; Tally.State.SOME -> onSome; Tally.State.NONE -> Color(0xFF131314) }
}

@Composable
internal fun stateColors(): StateColors { val t = tones; return remember(t) { StateColors(t) } }

private fun name(s: Tally.State) = when (s) { Tally.State.ALL -> say.stateAll; Tally.State.SOME -> say.stateSome; Tally.State.NONE -> say.stateNone }

@Composable
fun CalendarScreen(hub: Hub, st: CalendarState, pairs: (List<Shot>) -> List<Shot>, back: () -> Unit, show: (Set<LocalDate>) -> Unit, download: (List<Shot>) -> Unit, openTransfer: () -> Unit) {
    val all by hub.shots.collectAsStateWithLifecycle()
    val saved by hub.saved.collectAsStateWithLifecycle()
    val phase by hub.phase.collectAsStateWithLifecycle()
    val shelves by hub.shelves.collectAsStateWithLifecycle()
    val settings by hub.prefs.flow.collectAsStateWithLifecycle()
    val busy by hub.transfers.active.collectAsStateWithLifecycle()
    // Si solo quieres los JPG, un día está completo con los JPG.
    val shots = remember(all, settings.pair) { pairs(all) }
    val per = remember(shots, saved) { tally(shots, saved.keys) }
    var album by remember { mutableStateOf(false) }
    BackHandler { if (st.picked.isNotEmpty()) st.picked = emptySet() else back() }
    CalendarView(shots, per, shelves, st, phase, !busy, { s, m -> ShotImage(hub, s, false, m) }, back, show, { days ->
        download(shots.filter { it.key !in saved && (days.isEmpty() || it.day in days) }); st.picked = emptySet()
    }, { album = true }) { if (busy) TransferPill(hub, openTransfer) }
    if (album) AlbumSheet(shelves, st.picked.mapNotNull(shelves::of).toSet(), days = true, { album = false }) { id, name ->
        hub.addToAlbum(id, name, emptySet(), st.picked); st.picked = emptySet()
    }
}

/** Una casilla: un día, un mes o un año. Seleccionarla es seleccionar sus días. */
private class Slot(val id: String, val days: List<LocalDate>, val tally: Tally)

/** Dónde está cada casilla en pantalla, para seleccionar arrastrando. */
private class Board {
    var host: LayoutCoordinates? = null
    val cells = LinkedHashMap<String, LayoutCoordinates>()
    fun hit(p: Offset): String? = cells.entries.firstOrNull { (_, c) ->
        val h = host
        if (h == null || !h.isAttached || !c.isAttached) false
        else { val o = h.localPositionOf(c, Offset.Zero); p.x >= o.x && p.x < o.x + c.size.width && p.y >= o.y && p.y < o.y + c.size.height }
    }?.key
}

@Composable
fun CalendarView(
    shots: List<Shot>, per: Map<LocalDate, Tally>, shelves: Shelves, st: CalendarState, phase: Phase, idle: Boolean, photo: @Composable (Shot, Modifier) -> Unit, back: () -> Unit, show: (Set<LocalDate>) -> Unit,
    sync: (Set<LocalDate>) -> Unit, album: () -> Unit, above: @Composable () -> Unit = {},
) {
    val t = tones
    val online = phase is Phase.Online && idle
    val months = remember(per) { per.entries.groupBy({ YearMonth.from(it.key) }, { it }).mapValues { (_, l) -> Slot("", l.map { it.key }.sorted(), l.map { it.value }.sum()) } }
    val years = remember(months) { months.entries.groupBy({ it.key.year }, { it.value }).mapValues { (y, l) -> Slot("$y", l.flatMap { it.days }.sorted(), l.map { it.tally }.sum()) } }
    val slots: Map<String, Slot> = remember(per, st.view) {
        when (st.view) {
            CalView.DAYS -> per.entries.sortedBy { it.key }.associate { (d, n) -> "$d" to Slot("$d", listOf(d), n) }
            CalView.MONTHS -> months.entries.sortedBy { it.key }.associate { (m, s) -> "$m" to Slot("$m", s.days, s.tally) }
            CalView.YEARS -> years.entries.sortedBy { it.key }.associate { (y, s) -> "$y" to s }
            CalView.ACTIVITY -> emptyMap()
        }
    }
    fun open(id: String) = when (st.view) {
        CalView.DAYS -> show(setOf(LocalDate.parse(id)))
        CalView.MONTHS -> { st.goal = YearMonth.parse(id); st.view = CalView.DAYS }
        CalView.YEARS -> { st.goal = YearMonth.of(id.toInt(), 12); st.view = CalView.MONTHS }
        CalView.ACTIVITY -> {}
    }
    // De lo amplio a lo concreto: tocar un año lleva a sus meses, y tocar un mes, a sus días.
    LaunchedEffect(st.goal, st.view) {
        val g = st.goal ?: return@LaunchedEffect
        if (st.view == CalView.DAYS) st.days.scrollToItem(months.keys.sortedDescending().indexOf(g).coerceAtLeast(0))
        if (st.view == CalView.MONTHS) st.months.scrollToItem(years.keys.sortedDescending().indexOf(g.year).coerceAtLeast(0))
        st.goal = null
    }
    Box(Modifier.fillMaxSize().background(t.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(say.calendar, back) { LinkButton(phase) }
            Segments(listOf(Triple(CalView.DAYS, say.viewDays, null), Triple(CalView.MONTHS, say.viewMonths, null), Triple(CalView.YEARS, say.viewYears, null), Triple(CalView.ACTIVITY, say.viewActivity, null)),
                st.view, { st.view = it }, Modifier.padding(horizontal = 14.dp).padding(top = 4.dp))
            // En la actividad el color dice otra cosa: allí la leyenda es la suya.
            if (st.view != CalView.ACTIVITY) Legend(slots.values.map { it.tally })
            AnimatedContent(st.view, Modifier.weight(1f), { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "view") { v ->
                when (v) {
                    CalView.DAYS -> Picker(slots, st, st.days, ::open) { board ->
                        items(months.keys.sortedDescending(), { it.toString() }) { m -> Month(m, months.getValue(m), per, st, board) }
                    }
                    CalView.MONTHS -> Picker(slots, st, st.months, ::open) { board ->
                        items(years.keys.sortedDescending(), { it }) { y -> Year(y, years.getValue(y), months, st, board) }
                    }
                    CalView.YEARS -> Picker(slots, st, st.years, ::open) { board ->
                        items(years.keys.sortedDescending(), { it }) { y -> YearCard(years.getValue(y), st, board) }
                    }
                    CalView.ACTIVITY -> Activity(shots, per, photo, show)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp), Arrangement.spacedBy(8.dp)) {
            above()
            SyncBar(per, shelves, st, online, show, sync, album)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(all: Collection<Tally>) {
    val c = stateColors(); val t = tones
    val n = remember(all) { all.groupingBy { it.state }.eachCount() }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(18.dp), Arrangement.spacedBy(2.dp)) {
        for (s in listOf(Tally.State.ALL, Tally.State.SOME, Tally.State.NONE)) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(13.dp).clip(RoundedCornerShape(4.5.dp)).background(c.fill(s)))
            T("${name(s)} ${say.number(n[s] ?: 0)}", Type.small, t.soft, Modifier.padding(start = 7.dp), lines = 1)
        }
    }
}

/** Lista en la que tocar abre, mantener selecciona y arrastrar amplía la selección. Igual que en la rejilla de fotos. */
@Composable
private fun Picker(slots: Map<String, Slot>, st: CalendarState, list: LazyListState, open: (String) -> Unit, content: androidx.compose.foundation.lazy.LazyListScope.(Board) -> Unit) {
    val board = remember { Board() }
    val now by rememberUpdatedState(slots)
    val go by rememberUpdatedState(open)
    val tick = rememberTick()
    var edge by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(edge) { while (edge != 0f && isActive) { list.scrollBy(edge); delay(8) } }
    LazyColumn(
        Modifier.fillMaxSize().onPlaced { board.host = it }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var tapped = false
                val quick = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val c = awaitPointerEvent().changes.first()
                        if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop || c.isConsumed) break
                        if (!c.pressed) { tapped = true; break }
                    }
                    true
                }
                val first = board.hit(down.position)?.takeIf { (now[it]?.tally?.total ?: 0) > 0 } ?: return@awaitEachGesture
                if (tapped) {
                    if (st.picked.isEmpty()) go(first) else { tick(false); st.toggle(now.getValue(first).days) }
                } else if (quick == null) {
                    val base = st.picked
                    val adding = !base.containsAll(now.getValue(first).days)
                    val order = now.keys.toList()
                    val from = order.indexOf(first)
                    tick(true)
                    fun paint(to: Int) {
                        val days = order.subList(minOf(from, to), maxOf(from, to) + 1).flatMap { now[it]?.days.orEmpty() }.toSet()
                        val next = if (adding) base + days else base - days
                        if (next.size != st.picked.size) { tick(false); st.picked = next }
                    }
                    paint(from)
                    while (true) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.first()
                        c.consume()
                        if (!c.pressed) break
                        board.hit(c.position)?.let { id -> order.indexOf(id).takeIf { it >= 0 }?.let(::paint) }
                        val zone = 70.dp.toPx(); val low = size.height - 150.dp.toPx()
                        edge = when { c.position.y < zone -> -(zone - c.position.y) / 9; c.position.y > low -> (c.position.y - low) / 12; else -> 0f }
                    }
                    edge = 0f
                }
            }
        }, list, PaddingValues(start = 14.dp, end = 14.dp, bottom = 190.dp),
    ) { content(board) }
}

private fun CalendarState.toggle(days: List<LocalDate>) { picked = if (picked.containsAll(days)) picked - days.toSet() else picked + days }

/** Casilla con el color de su estado. */
@Composable
private fun Cell(id: String, days: List<LocalDate>, n: Tally?, st: CalendarState, board: Board, modifier: Modifier, title: String, corner: Float = 12f, content: @Composable (Color) -> Unit) {
    val t = tones; val c = stateColors()
    if (n == null || n.total == 0) { Box(modifier, Alignment.Center) { content(t.soft.copy(alpha = .55f)) }; return }
    val on = st.picked.isNotEmpty() && st.picked.containsAll(days)
    val part = !on && st.picked.isNotEmpty() && days.any { it in st.picked }
    val s by animateFloatAsState(if (on) .84f else 1f, spring(dampingRatio = .65f, stiffness = 700f), label = "cell")
    val shape = RoundedCornerShape(corner.dp)
    Box(
        modifier.onGloballyPositioned { board.cells[id] = it }
            .then(if (on || part) Modifier.border(2.2.dp, t.ink.copy(alpha = if (on) 1f else .35f), shape) else Modifier)
            .semantics { contentDescription = "$title, ${say.savedOf(n.saved, n.total)}"; selected = on; onClick { st.toggle(days); true } },
        Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = s; scaleY = s }.clip(shape).background(c.fill(n.state)), Alignment.Center) {
            content(c.ink(n.state))
        }
    }
}

@Composable
private fun Head(title: String, n: Tally, days: List<LocalDate>, st: CalendarState) {
    val on = st.picked.isNotEmpty() && st.picked.containsAll(days)
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, Type.head)
            T(say.savedOf(n.saved, n.total), Type.small, tones.soft)
        }
        Box(Modifier.clip(RoundedCornerShape(12.dp)).press({ st.toggle(days) }).padding(horizontal = 12.dp, vertical = 11.dp)) { T(if (on) say.deselect else say.selectOne, Type.chip, tones.soft) }
    }
}

/**
 * Cuánto hay ya en el móvil, en la escala de marcas de un objetivo: la misma idea que el anillo de las descargas.
 * Cada marca vale lo mismo y la quinta es más larga. Con algo guardado siempre hay una encendida, y si falta algo,
 * por poco que sea, queda una sin encender.
 */
@Composable
private fun Gauge(n: Tally, marks: Int, step: Dp, height: Dp, rest: Color) {
    val lit = (n.saved * marks / n.total.coerceAtLeast(1)).coerceIn(if (n.saved > 0) 1 else 0, if (n.missing > 0) marks - 1 else marks)
    val on = stateColors().all
    Canvas(Modifier.size(step * marks, height)) {
        val s = step.toPx()
        for (i in 0 until marks) {
            val x = (i + .5f) * s
            val h = if (i % 5 == 0 || i == marks - 1) size.height else size.height * .62f
            drawLine(if (i < lit) on else rest, Offset(x, size.height - h), Offset(x, size.height), s * .5f)
        }
    }
}

/** El dato pequeño, algo más suave que el número. En blanco sobre naranja, entero: ya va justo de contraste. */
private fun quiet(ink: Color) = if (ink == Color.White) ink else ink.copy(alpha = .78f)

private val DayNumber = Type.num.copy(fontSize = 16.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
private val DayCount = Type.num.copy(fontSize = 11.sp, lineHeight = 12.sp, textAlign = TextAlign.Center)

@Composable
private fun Month(m: YearMonth, all: Slot, per: Map<LocalDate, Tally>, st: CalendarState, board: Board) = Column(Modifier.padding(bottom = 18.dp)) {
    Head(monthTitle(m), all.tally, all.days, st)
    Row(Modifier.padding(bottom = 4.dp)) { for (d in say.weekdays) T(d, Type.small.copy(textAlign = TextAlign.Center), tones.soft, Modifier.weight(1f)) }
    val lead = m.atDay(1).dayOfWeek.value - 1
    for (w in 0 until (lead + m.lengthOfMonth() + 6) / 7) Row {
        for (k in 0..6) {
            val n = w * 7 + k - lead + 1
            val box = Modifier.weight(1f).aspectRatio(1f).padding(2.5.dp)
            if (n !in 1..m.lengthOfMonth()) { Spacer(box); continue }
            val d = m.atDay(n)
            Cell("$d", listOf(d), per[d], st, board, box, dayTitle(d)) { ink ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T("$n", DayNumber, ink)
                    per[d]?.let {
                        T(if (it.state == Tally.State.SOME) "${it.saved}/${it.total}" else "${it.total}", DayCount, quiet(ink))
                        if (it.state == Tally.State.SOME) { Spacer(Modifier.height(2.dp)); Gauge(it, 11, 3.dp, 5.dp, ink.copy(alpha = .3f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Year(y: Int, all: Slot, months: Map<YearMonth, Slot>, st: CalendarState, board: Board) = Column(Modifier.padding(bottom = 22.dp)) {
    Head("$y", all.tally, all.days, st)
    for (q in 0..3) Row {
        for (k in 1..3) {
            val m = YearMonth.of(y, q * 3 + k)
            val s = months[m]
            Cell("$m", s?.days.orEmpty(), s?.tally, st, board, Modifier.weight(1f).aspectRatio(1.32f).padding(3.5.dp), monthTitle(m), 16f) { ink ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(monthName(m), Type.label, ink)
                    if (s != null) {
                        T(if (s.tally.state == Tally.State.SOME) "${say.number(s.tally.saved)}/${say.number(s.tally.total)}" else say.number(s.tally.total), Type.num.copy(fontSize = 13.sp), quiet(ink))
                        if (s.tally.state == Tally.State.SOME) { Spacer(Modifier.height(7.dp)); Gauge(s.tally, 21, 3.6.dp, 9.dp, ink.copy(alpha = .3f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearCard(s: Slot, st: CalendarState, board: Board) =
    Cell(s.id, s.days, s.tally, st, board, Modifier.padding(bottom = 10.dp).fillMaxWidth().height(124.dp), s.id, 24f) { ink ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(s.id, Type.huge.copy(fontSize = 44.sp, lineHeight = 48.sp), ink)
                if (s.tally.state == Tally.State.SOME) { Spacer(Modifier.height(6.dp)); Gauge(s.tally, 36, 4.dp, 13.dp, ink.copy(alpha = .3f)) }
            }
            Column(horizontalAlignment = Alignment.End) {
                T(say.files(s.tally.total), Type.label, ink)
                T(say.savedOf(s.tally.saved, s.tally.total), Type.small, quiet(ink))
                T(say.days(s.days.size), Type.small, quiet(ink))
            }
        }
    }

/** Lo que se puede hacer con los días elegidos o, sin ninguno, con todo lo que falta. */
@Composable
private fun SyncBar(per: Map<LocalDate, Tally>, shelves: Shelves, st: CalendarState, online: Boolean, show: (Set<LocalDate>) -> Unit, sync: (Set<LocalDate>) -> Unit, album: () -> Unit) {
    val t = tones
    val picking = st.picked.isNotEmpty()
    val n = remember(per, st.picked) { (if (picking) st.picked.mapNotNull { per[it] } else per.values).sum() }
    // En la actividad se mira: la barra solo estorbaría.
    if (n.total == 0 || (st.view == CalView.ACTIVITY && !picking)) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface).padding(6.dp)) {
        if (picking) {
            // Con días elegidos, el recuento arriba y las tres acciones debajo, a la vista y sin recortes.
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    T(say.daysPicked(st.picked.size), Type.label, lines = 1)
                    val where = st.picked.mapNotNull(shelves::of).distinct().singleOrNull()
                    T((if (n.missing == 0) say.nothingPending else say.pendingSize(n.missing, sizeText(n.missingBytes))) + (where?.let { ". " + say.inAlbum(it.name) } ?: ""), Type.small, t.soft, lines = 1)
                }
                IconBtn(Icons.Close, say.clearSelection, { st.picked = emptySet() })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconBtn(Icons.Album, say.addToAlbum, album, Modifier.size(56.dp), bg = t.raised)
                val go = n.missing > 0 && online
                if (go) IconBtn(Icons.Image, say.viewPhotos, { show(st.picked) }, Modifier.size(56.dp), bg = t.raised)
                if (go) Primary(say.syncNow + " " + say.number(n.missing), { sync(st.picked) }, Modifier.weight(1f), Icons.Download)
                else Quiet(say.viewPhotos, { show(st.picked) }, Modifier.weight(1f), Icons.Image)
            }
            return@Column
        }
        val hint = when (st.view) { CalView.DAYS -> say.hintDays; CalView.MONTHS -> say.hintMonths; CalView.YEARS -> say.hintYears; CalView.ACTIVITY -> null }
        if (hint != null) T(hint, Type.small, t.soft, Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 14.dp).padding(vertical = 8.dp)) {
                T(if (n.missing == 0) say.nothingPending else say.pendingSize(n.missing, ""), Type.label, lines = 1)
                T(if (n.missing > 0) sizeText(n.missingBytes) else say.files(n.total), Type.small, t.soft, lines = 1)
            }
            if (n.missing > 0 && online) Primary(say.syncAll, { sync(emptySet()) }, icon = Icons.Download)
        }
    }
}
