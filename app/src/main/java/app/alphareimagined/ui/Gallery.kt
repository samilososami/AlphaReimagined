package app.alphareimagined.ui

import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.Canvas
import app.alphareimagined.core.daysText
import app.alphareimagined.core.Album
import app.alphareimagined.core.say
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.ASIDE
import app.alphareimagined.Count
import app.alphareimagined.Copy
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.Transfer
import app.alphareimagined.core.Folder
import app.alphareimagined.core.Group
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Link
import app.alphareimagined.core.Query
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Sort
import app.alphareimagined.core.Subject
import app.alphareimagined.core.dayTitle
import app.alphareimagined.core.folders
import app.alphareimagined.core.pairing
import app.alphareimagined.core.select
import app.alphareimagined.core.shortDay
import app.alphareimagined.data.PairMode
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado de la galería que sobrevive a entrar y salir del visor. */
class GalleryState {
    var query by mutableStateOf(Query())
    var folder by mutableStateOf<String?>(null)
    var picked by mutableStateOf<Set<String>>(emptySet())
    var visible: List<Shot> = emptyList()
    val grid = LazyGridState()

    private class Place(val query: Query, val folder: String?, val item: Int, val offset: Int)
    /** Dónde se estaba antes de buscar parecidas. */
    private var before: Place? = null
    /** Punto al que ir en cuanto llegue la lista de la consulta actual. */
    internal var goal by mutableStateOf<Pair<Int, Int>?>(null)

    fun findLike(key: String) {
        if (query.like == null) before = Place(query, folder, grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        query = Query(like = key); folder = null; goal = 0 to 0
    }
    /** Vuelve a lo que se estaba viendo, en el mismo punto. */
    fun leaveLike() {
        val b = before; before = null
        query = b?.query ?: query.copy(like = null); folder = b?.folder
        if (b != null) goal = b.item to b.offset
    }
}

@Composable
fun GalleryScreen(hub: Hub, st: GalleryState, back: () -> Unit, view: (Int) -> Unit, download: (List<Shot>) -> Unit, openTransfer: () -> Unit, openCable: () -> Unit = {}, openCalendar: () -> Unit) {
    val t = tones
    val shots by hub.shots.collectAsStateWithLifecycle()
    val metas by hub.metas.collectAsStateWithLifecycle()
    val saved by hub.saved.collectAsStateWithLifecycle()
    val phase by hub.phase.collectAsStateWithLifecycle()
    val reading by hub.reading.collectAsStateWithLifecycle()
    val indexing by hub.indexing.collectAsStateWithLifecycle()
    val settings by hub.prefs.flow.collectAsStateWithLifecycle()
    val trouble by hub.trouble.collectAsStateWithLifecycle()
    val notice by hub.notice.collectAsStateWithLifecycle()
    val shelves by hub.shelves.collectAsStateWithLifecycle()
    val seen by hub.curator.glances.collectAsStateWithLifecycle()
    val looking by hub.curator.looking.collectAsStateWithLifecycle()
    val comparing by hub.curator.comparing.collectAsStateWithLifecycle()
    // null si está apagado o este móvil no puede: entonces no se ofrece nada de esto.
    val glances = seen.takeIf { settings.recognize && hub.curator.able }
    LaunchedEffect(glances == null) { if (glances == null) st.query = st.query.run { copy(subjects = emptySet(), like = null, text = null, group = if (group in SMART) Group.NONE else group) } }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var shelving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Album?>(null) }
    var searching by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf<List<Heap>?>(null) }
    val q = st.query

    // La lista va siempre con la consulta de la que ha salido: al cambiar de una a otra, durante un instante se sigue
    // viendo la anterior, y hay que tratarla como lo que es.
    val found by produceState(Query() to emptyList<Shot>(), shots, metas, saved, q, if (q.subjects.isNotEmpty() || q.like != null || q.text != null) glances else null) {
        value = withContext(Dispatchers.Default) { q to select(shots, metas, saved.keys, q, glances.orEmpty(), q.text?.let { hub.curator.lexicon.search(it, glances.orEmpty()) }) }
    }
    val (asked, list) = found
    LaunchedEffect(found, st.goal) { st.goal?.takeIf { asked == st.query && list.isNotEmpty() }?.let { (item, offset) -> st.goal = null; st.grid.scrollToItem(item, offset) } }
    val shelf by produceState(Group.NONE to emptyList<Folder>(), list, metas, q.group, shelves, if (q.group in SMART) glances else null) { value = withContext(Dispatchers.Default) { q.group to folders(list, metas, q.group, shelves, glances.orEmpty()) } }
    val dirs = if (shelf.first == q.group) shelf.second else emptyList()
    val open = dirs.firstOrNull { it.id == st.folder }
    val showing = if (q.group == Group.NONE) list else open?.shots.orEmpty()
    st.visible = showing
    val usb = (phase as? Phase.Online)?.link == Link.USB
    // Si la cámara deja leer trozos, las miniaturas pasan a la vista previa buena.
    val sharp = phase is Phase.Online && hub.source?.canPeek == true
    val online = phase is Phase.Online
    val busy by hub.transfers.active.collectAsStateWithLifecycle()
    val fresh = remember(list, saved, settings.pair) { keepPairs(list.filter { it.key !in saved }, settings.pair) }
    val chosen = remember(st.picked, shots, settings.pair) { keepPairs(shots.filter { it.key in st.picked }, settings.pair) }

    // De cada serie, la más nítida que aún no esté en el móvil.
    val sharpest = remember(dirs, open, saved, settings.pair) { if (q.group != Group.ALIKE) emptyList() else keepPairs((open?.let(::listOf) ?: dirs).flatMap { d -> d.shots.filter { it.key in d.best && it.key !in saved } }, settings.pair) }

    // Las que sobran de cada serie: todas menos la más nítida, y solo si ya se sabe cuál es.
    val spare = remember(dirs, open) { if (q.group != Group.ALIKE) emptyList() else (open?.let(::listOf) ?: dirs).filter { it.best.isNotEmpty() }.flatMap { d -> val stems = d.shots.filter { it.key in d.best }.map { it.stem }.toSet(); d.shots.filter { it.stem !in stems } } }
    // Las apartadas no son una copia: en el móvil ya no están enteras.
    val here = remember(saved) { saved.filterValues { !it.startsWith(ASIDE) }.keys }
    fun clean() { cleaning = heaps(shots.filter { it.key in st.picked }, open?.takeIf { q.group != Group.ALIKE }?.let { it.title to it.shots }, shots, here, spare, q.kinds == setOf(Kind.RAW)) }

    fun group(g: Group) { st.query = q.copy(group = if (q.group == g) Group.NONE else g, like = null); st.folder = null }
    fun leave() { when { st.picked.isNotEmpty() -> st.picked = emptySet(); st.folder != null -> st.folder = null; q.like != null -> st.leaveLike(); else -> back() } }
    BackHandler { leave() }

    Box(Modifier.fillMaxSize().background(t.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Back, say.back, { if (st.folder != null) st.folder = null else if (q.like != null) st.leaveLike() else back() })
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    T(open?.title ?: modelOf(phase), Type.head, lines = 1)
                    T(subtitle(phase, reading, indexing, looking, comparing.takeIf { q.group == Group.ALIKE }, dirs.size, open?.shots?.size ?: list.size), Type.small, t.soft, lines = 1)
                }
                LinkButton(phase)
                IconBtn(Icons.Calendar, say.calendar, openCalendar, tint = if (q.days.isNotEmpty()) t.accentInk else t.ink)
                IconBtn(Icons.Filter, say.sortFilter, { sheet = Sheet.FILTER }, tint = if (q.narrowed || q.sort != Sort.DATE || q.ascending) t.accentInk else t.ink)
            }
            AnimatedVisibility(reading != null && shots.isNotEmpty()) { ReadingBar(reading, Modifier.padding(horizontal = 18.dp).padding(top = 6.dp, bottom = 2.dp)) }
            AnimatedVisibility(looking != null && reading == null && q.group in SMART && open == null) { ReadingBar(looking, Modifier.padding(horizontal = 18.dp).padding(top = 6.dp, bottom = 2.dp)) }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                if (glances != null && shots.isNotEmpty() && q.like == null) Chip(q.text ?: say.searchPhotos, q.text != null, { if (q.text != null) st.query = q.copy(text = null) else searching = true }, icon = Icons.Search, trailing = if (q.text != null) Icons.Close else null)
                q.like?.let { k -> shots.firstOrNull { it.key == k } }?.let { s -> Chip(say.similarTo(s.name.substringBeforeLast('.')), true, { st.leaveLike() }, icon = Icons.Similar, trailing = Icons.Close) }
                val plain = q.group == Group.NONE || q.group in SMART
                Chip(if (plain) say.folders else say.title(q.group), !plain, { sheet = Sheet.GROUP }, icon = if (plain) Icons.Folder else iconOf(q.group))
                if (glances != null && shots.isNotEmpty()) for (g in SMART) Chip(say.title(g), q.group == g, { group(g) }, icon = iconOf(g))
                Chip(say.notDownloaded, q.onlyNew, { st.query = q.copy(onlyNew = !q.onlyNew) })
                for (k in listOf(Kind.JPEG, Kind.RAW, Kind.VIDEO)) if (shots.any { it.kind == k })
                    Chip(say.title(k), k in q.kinds, { st.query = q.copy(kinds = if (k in q.kinds) q.kinds - k else q.kinds + k) })
                if (q.log || shots.any { metas[it.key]?.gamma?.log == true }) Chip(say.logOnly, q.log, { st.query = q.copy(log = !q.log, kinds = if (q.log) q.kinds else emptySet()) }, icon = Icons.Curve)
                if (q.days.isNotEmpty()) Chip(daysText(q.days), true, { st.query = q.copy(days = emptySet()) }, trailing = Icons.Close)
                q.subjects.forEach { s -> Chip(say.title(s), true, { st.query = q.copy(subjects = q.subjects - s) }, icon = iconOf(s), trailing = Icons.Close) }
                q.shape?.let { Chip(say.title(it), true, { st.query = q.copy(shape = null) }, trailing = Icons.Close) }
                q.lenses.forEach { l -> Chip(l, true, { st.query = q.copy(lenses = q.lenses - l) }, trailing = Icons.Close) }
                q.places.forEach { l -> Chip(l, true, { st.query = q.copy(places = q.places - l) }, trailing = Icons.Close) }
                q.iso.forEach { l -> Chip("ISO ${say.title(l).lowercase()}", true, { st.query = q.copy(iso = q.iso - l) }, trailing = Icons.Close) }
            }
            notice?.let { n ->
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.raised).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(n, Type.small, modifier = Modifier.weight(1f).padding(vertical = 12.dp)); IconBtn(Icons.Close, say.close, hub::noticeSeen)
                }
            }
            if (phase is Phase.Lost || phase is Phase.Connecting) LostBar(phase, hub::retry)
            else if (hub.source?.pickedOnly == true && reading == null) PickedBar(hub::wholeCard)
            else hub.source?.limit?.let { T(it, Type.small, t.soft, Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) }
            Box(Modifier.weight(1f)) {
                when {
                    list.isEmpty() -> Empty(reading, shots.isEmpty(), usb, trouble, hub::rescan) { st.query = Query(group = q.group, sort = q.sort, ascending = q.ascending) }
                    q.group == Group.ALIKE && dirs.isEmpty() -> if (shelf.first == q.group) NoSeries(looking != null)
                    q.group != Group.NONE && open == null -> FolderGrid(hub, dirs, sharp, saved, { id -> if (q.group == Group.SUBJECT) Subject.entries.firstOrNull { it.name == id }?.let(::iconOf) else null }, if (q.group == Group.ALBUM) { id -> shelves.albums.firstOrNull { "${it.id}" == id }?.let { a -> { editing = a } } } else { _ -> null }) { st.folder = it }
                    else -> ShotGrid(hub, showing, st, saved, open?.best.orEmpty(), sharp, settings.columns, asked.sort == Sort.DATE && asked.like == null && (asked.text == null || asked.ascending) && q.group != Group.DAY && q.group != Group.ALIKE,
                        { hub.prefs.update { s -> s.copy(columns = it) } }, { view(it) })
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp), Arrangement.spacedBy(8.dp)) {
            if (busy) TransferPill(hub, openTransfer)
            val n = if (chosen.isNotEmpty()) chosen else if (q.group == Group.ALIKE) sharpest else if (st.folder != null) keepPairs(showing.filter { it.key !in saved }, settings.pair) else fresh
            // Con todo ya en el móvil, lo que queda por hacer es liberar la tarjeta.
            val able = hub.source?.canDelete == true
            // Por Wi-Fi no se puede borrar, pero sí decir cuánto se liberaría con el cable.
            val wipe = online && !busy && reading == null && shots.isNotEmpty() && (able || (phase as Phase.Online).link == Link.WIFI)
            // Lo que ya está en el móvil y se puede quitar de la tarjeta, comprobado en el propio móvil.
            val loose by produceState(0 to 0L, wipe, shots, saved) { if (wipe) value = hub.sweeper.copies(shots.filter { it.key in here }).let { c -> val l = shots.filter { s -> c[s.key].let { it != null && it != Copy.NONE } }; l.size to l.sumOf { it.size } } }
            val total = remember(shots) { shots.sumOf { it.size } }
            // Sin nada que descargar, la barra entera es la tarjeta por vaciar.
            val clear = wipe && n.isEmpty() && (able || loose.first > 0)
            AnimatedVisibility(clear, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) { FreeStrip(loose.second, loose.first, if (total > 0) loose.second / total.toFloat() else 0f, go = ::clean) }
            AnimatedVisibility(!clear && online && !busy && (chosen.isNotEmpty() || (n.isNotEmpty() && reading == null)), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (chosen.isNotEmpty()) IconBtn(Icons.Close, say.clearSelection, { st.picked = emptySet() })
                    val size = n.sumOf { it.size }
                    Column(Modifier.weight(1f).padding(start = if (chosen.isEmpty()) 14.dp else 2.dp)) {
                        T(if (chosen.isNotEmpty()) say.picked(chosen.size) else if (q.group == Group.ALIKE) say.sharpest(n.distinctBy { it.stem }.size) else if (wipe) say.fresh(n.size) else say.pending(n.size), Type.label, lines = 1)
                        if (size > 0) T(sizeText(size), Type.small, t.soft)
                    }
                    if (chosen.isNotEmpty()) IconBtn(Icons.Album, say.addToAlbum, { shelving = true }, Modifier.padding(end = 4.dp))
                    if (wipe && (able || (chosen.isEmpty() && loose.first > 0))) FreeChip(if (chosen.isNotEmpty()) size else loose.second, Modifier.padding(end = 6.dp), ::clean)
                    Primary(if (chosen.isEmpty() && q.group != Group.ALIKE && !wipe) say.downloadAll else say.download, { download(n); st.picked = emptySet() }, icon = Icons.Download.takeIf { chosen.isEmpty() || !wipe })
                }
            }
        }
    }
    if (shelving) {
        val picked = remember(st.picked, shots) { shots.filter { it.key in st.picked } }
        AlbumSheet(shelves, picked.mapNotNullTo(HashSet(), shelves::of), days = false, { shelving = false }) { id, name -> hub.addToAlbum(id, name, st.picked, emptySet()); st.picked = emptySet() }
    }
    if (searching && glances != null) SearchSheet(hub.curator.lexicon, remember(shots, glances) { shots.mapNotNull { s -> glances[s.key]?.let { s.key to it } }.toMap() }, looking != null || reading != null, { searching = false }) { st.query = q.copy(text = it, group = Group.NONE); st.folder = null }
    cleaning?.let { h ->
        if (hub.source?.canDelete == false && hub.sweeper.flow.value == null) Sheet({ cleaning = null }) { CableCard(remember(h) { h.filter { it.title == say.sweepCopied || it.partner.isNotEmpty() } }) { cleaning = null; openCable() } }
        else CleanSheet(hub, h) { cleaning = null; st.picked = emptySet() }
    }
    editing?.let { a -> EditAlbumSheet(a, shelves, { editing = null }, { hub.renameAlbum(a, it) }) { hub.dropAlbum(a) } }
    sheet?.let { s -> GallerySheet(s, st, shots, metas, indexing, sharp, glances) { sheet = null } }
}

internal fun keepPairs(l: List<Shot>, m: PairMode) = pairing(l, when (m) { PairMode.BOTH -> null; PairMode.JPEG -> Kind.JPEG; PairMode.RAW -> Kind.RAW })

private fun modelOf(p: Phase) = when (p) { is Phase.Online -> p.model; is Phase.Lost -> p.model; else -> say.card }

private fun Count.percent() = 100 * done / total.coerceAtLeast(1)

private fun subtitle(p: Phase, r: Count?, i: Count?, look: Count?, sharp: Count?, series: Int, n: Int) = when {
    p is Phase.Lost -> say.disconnected
    r != null && r.total > 0 -> say.reading(r.done, r.total)
    look != null -> say.looking(say.files(n), look.percent())
    sharp != null -> say.comparing(series, sharp.percent())
    i != null -> say.indexing(say.files(n), i.percent())
    p is Phase.Online -> say.over(say.files(n), p.link == Link.USB)
    else -> say.files(n)
}

@Composable
private fun LostBar(p: Phase, retry: () -> Unit) {
    val t = tones
    Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.raised).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(if (p is Phase.Connecting) p.what else say.connectionLost, Type.chip, modifier = Modifier.weight(1f).padding(vertical = 15.dp))
        if (p is Phase.Lost) Chip(say.reconnect, true, retry)
    }
}

@Composable
private fun PickedBar(all: () -> Unit) {
    val t = tones
    Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(t.raised).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(say.pickedOnly, Type.chip, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
        Chip(say.showAll, true, all)
    }
}

@Composable
private fun Empty(reading: Count?, none: Boolean, usb: Boolean, trouble: String?, again: () -> Unit, clear: () -> Unit) {
    val t = tones
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        if (reading != null) { AlphaLoader(Modifier.size(84.dp)); Spacer(Modifier.height(18.dp)); T(say.readingCard, Type.head); ReadingBar(reading, Modifier.padding(top = 18.dp).fillMaxWidth(.8f)) }
        else if (none) {
            val why = trouble ?: if (usb) say.emptyUsb else say.emptyWifi
            T(say.emptyTitle, Type.head)
            T(why, Type.body.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), t.soft, Modifier.padding(top = 6.dp, bottom = 18.dp))
            val report = rememberReport()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Quiet(say.shareLog, report); Primary(say.retry, again) }
        }
        else { T(say.noMatch, Type.head); Spacer(Modifier.height(16.dp)); Quiet(say.clearFilters, clear) }
    }
}

/** Ninguna serie, o ninguna todavía. */
@Composable
private fun NoSeries(looking: Boolean) = Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    val center = Type.body.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (looking) { AlphaLoader(Modifier.size(84.dp)); Spacer(Modifier.height(18.dp)); T(say.stillLooking, Type.head.copy(textAlign = center.textAlign)) } else T(say.noSeries, Type.head)
    T(say.noSeriesNote, center, tones.soft, Modifier.padding(top = 6.dp))
}

/** Cuánto se lleva leído de la tarjeta, en la misma escala fina que el resto de la app. */
@Composable
fun ReadingBar(count: Count?, modifier: Modifier = Modifier) {
    val t = tones
    // Al terminar se queda el último valor mientras se recoge.
    var last by remember { mutableStateOf(Count(0, 0)) }
    LaunchedEffect(count) { if (count != null) last = count }
    val part by animateFloatAsState(if (last.total > 0) (last.done / last.total.toFloat()).coerceIn(0f, 1f) else 0f, tween(420), label = "reading")
    Row(modifier.fillMaxWidth().semantics { progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(18.dp)) {
            val n = 61; val gap = size.width / (n - 1)
            for (k in 0 until n) {
                val on = part > 0f && k <= part * (n - 1); val long = k % 10 == 0
                // La marca por la que va crece un poco: se ve avanzar aunque el número tarde en cambiar.
                val near = (1 - kotlin.math.abs(k - part * (n - 1)) / 2.2f).coerceAtLeast(0f)
                val h = size.height * ((if (long) .72f else .42f) + .28f * near)
                drawLine(if (on) t.accent else t.ink.copy(alpha = .16f), Offset(k * gap, (size.height - h) / 2), Offset(k * gap, (size.height + h) / 2), 2.2.dp.toPx(), StrokeCap.Round)
            }
        }
        T("${(part * 100).toInt()} %", Type.num.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), modifier = Modifier.width(46.dp))
    }
}

@Composable
fun TransferPill(hub: Hub, onClick: () -> Unit) {
    val t = tones
    val now by hub.transfers.flow.collectAsStateWithLifecycle()
    val tr = now ?: return
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.ink).press(onClick).height(58.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        AlphaLoader(Modifier.size(28.dp))
        T(if (tr.state == Transfer.State.RECONNECTING) say.reconnecting else say.of(tr.index + 1, tr.items.size), Type.num.copy(fontSize = Type.label.fontSize), t.bg, Modifier.weight(1f))
        T("${(tr.fraction * 100).toInt()} %", Type.num.copy(fontSize = Type.label.fontSize), t.bg)
    }
}

/** Miniatura que mejora sola: primero la que da la cámara, luego la nítida si hay cable. */
@Composable
fun ShotImage(hub: Hub, shot: Shot, sharp: Boolean, modifier: Modifier = Modifier) {
    val first = remember(shot.key) { hub.images.peekMemory(shot) }
    var bmp by remember(shot.key) { mutableStateOf<Bitmap?>(first) }
    val fade = remember(shot.key) { Animatable(if (first != null) 1f else 0f) }
    LaunchedEffect(shot.key, sharp) {
        try {
            if (bmp == null) { delay(40); bmp = hub.images.thumb(shot); fade.animateTo(1f, tween(180)) }
            if (sharp) { delay(if (hub.source?.link == Link.WIFI) 380 else 120); hub.images.sharp(shot)?.let { bmp = it }; fade.snapTo(1f) }
        } catch (_: IOException) {
        }
    }
    bmp?.let { Image(remember(it) { it.asImageBitmap() }, null, modifier.graphicsLayer { alpha = fade.value }, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium) }
}

private sealed interface Cell {
    data class Day(val title: String, val shots: List<Shot>) : Cell
    data class Photo(val shot: Shot, val index: Int) : Cell
}

@Composable
private fun ShotGrid(
    hub: Hub, shots: List<Shot>, st: GalleryState, saved: Map<String, String>, best: Set<String>, sharp: Boolean, columns: Int, days: Boolean,
    setColumns: (Int) -> Unit, view: (Int) -> Unit,
) {
    val cells = remember(shots, days) {
        buildList {
            if (!days) shots.forEachIndexed { i, s -> add(Cell.Photo(s, i)) }
            else {
                var i = 0
                while (i < shots.size) {
                    val d = shots[i].day
                    var j = i
                    while (j < shots.size && shots[j].day == d) j++
                    add(Cell.Day(dayTitle(d), shots.subList(i, j)))
                    for (k in i until j) add(Cell.Photo(shots[k], k))
                    i = j
                }
            }
        }
    }
    val now by rememberUpdatedState(cells)
    val cols by rememberUpdatedState(columns)
    val tick = rememberTick()
    val scope = rememberCoroutineScope()
    var edge by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(edge) { while (edge != 0f && isActive) { st.grid.scrollBy(edge); delay(8) } }

    fun hit(p: Offset): Cell? = st.grid.layoutInfo.visibleItemsInfo.firstOrNull {
        p.x >= it.offset.x && p.x < it.offset.x + it.size.width && p.y >= it.offset.y && p.y < it.offset.y + it.size.height
    }?.let { now.getOrNull(it.index) }
    fun toggle(s: Shot) { tick(false); st.picked = if (s.key in st.picked) st.picked - s.key else st.picked + s.key }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = constraints.maxHeight
        LazyVerticalGrid(
            GridCells.Fixed(columns),
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var tapped = false
                    var pinch = false
                    val quick = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.changes.size > 1) { pinch = true; break }
                            val c = e.changes.first()
                            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop || c.isConsumed) break
                            if (!c.pressed) { tapped = true; break }
                        }
                        true
                    }
                    when {
                        tapped -> (hit(down.position) as? Cell.Photo)?.let { if (st.picked.isNotEmpty()) toggle(it.shot) else view(it.index) }
                        pinch -> {
                            // Pellizcar cambia el número de columnas.
                            var zoom = 1f
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                if (e.changes.none { it.pressed }) break
                                zoom *= e.calculateZoom()
                                e.changes.forEach { it.consume() }
                                if (zoom > 1.28f && cols > 2) { setColumns(cols - 1); tick(false); zoom = 1f }
                                if (zoom < .78f && cols < 6) { setColumns(cols + 1); tick(false); zoom = 1f }
                            }
                        }
                        quick == null -> {
                            // Mantener pulsado y arrastrar selecciona un tramo, como en la galería.
                            val from = (hit(down.position) as? Cell.Photo) ?: return@awaitEachGesture
                            val base = st.picked
                            val adding = from.shot.key !in base
                            tick(true)
                            fun paint(to: Int) {
                                val r = minOf(from.index, to)..maxOf(from.index, to)
                                val keys = now.asSequence().filterIsInstance<Cell.Photo>().filter { it.index in r }.map { it.shot.key }.toSet()
                                val next = if (adding) base + keys else base - keys
                                if (next.size != st.picked.size) { tick(false); st.picked = next }
                            }
                            paint(from.index)
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                val c = e.changes.first()
                                if (!c.pressed) { c.consume(); break }
                                c.consume()
                                (hit(c.position) as? Cell.Photo)?.let { paint(it.index) }
                                val zone = 90.dp.toPx()
                                edge = when { c.position.y < zone -> -(zone - c.position.y) / 9; c.position.y > height - zone -> (c.position.y - height + zone) / 9; else -> 0f }
                            }
                            edge = 0f
                        }
                    }
                }
            },
            st.grid, PaddingValues(start = 3.dp, end = 3.dp, bottom = 190.dp), verticalArrangement = Arrangement.spacedBy(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items(cells, { if (it is Cell.Day) "d" + it.shots.first().key else (it as Cell.Photo).shot.key }, { if (it is Cell.Day) GridItemSpan(maxLineSpan) else GridItemSpan(1) }, { it is Cell.Day }) { c ->
                when (c) {
                    is Cell.Day -> DayHeader(c, st)
                    is Cell.Photo -> Thumb(hub, c.shot, sharp, c.shot.key in st.picked, st.picked.isNotEmpty(), c.shot.key in saved, if (c.shot.key !in best) 0 else if (columns <= 3) 2 else 1, Modifier.animateItem()) {
                        if (st.picked.isNotEmpty()) toggle(c.shot) else view(c.index)
                    }
                }
            }
        }
        if (cells.size > columns * 12) Scrubber(st.grid, cells.size, height, { i -> scope.launch { st.grid.scrollToItem(i) } }) { i ->
            (cells.getOrNull(i) as? Cell.Photo)?.shot?.day?.let(::shortDay) ?: (cells.getOrNull(i) as? Cell.Day)?.shots?.first()?.day?.let(::shortDay)
        }
    }
}

@Composable
private fun DayHeader(d: Cell.Day, st: GalleryState) {
    val t = tones
    val keys = remember(d) { d.shots.map { it.key } }
    val all = keys.all { it in st.picked }
    Row(Modifier.fillMaxWidth().padding(start = 13.dp, end = 5.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(d.title, Type.label, modifier = Modifier.weight(1f))
        Box(Modifier.clip(RoundedCornerShape(12.dp)).press({ st.picked = if (all) st.picked - keys.toSet() else st.picked + keys }).padding(horizontal = 12.dp, vertical = 11.dp)) {
            T(if (all) say.deselect else say.select(keys.size), Type.chip, t.soft)
        }
    }
}

@Composable
private fun Thumb(hub: Hub, shot: Shot, sharp: Boolean, picked: Boolean, picking: Boolean, saved: Boolean, best: Int, modifier: Modifier, click: () -> Unit) {
    val t = tones
    val s by animateFloatAsState(if (picked) .88f else 1f, spring(dampingRatio = .65f, stiffness = 700f), label = "pick")
    Box(modifier.aspectRatio(1f).background(if (picked) t.accent.copy(alpha = .25f) else Color.Transparent).semantics {
        contentDescription = shot.name + (if (saved) say.alreadySaved else "") + (if (best > 0) ", " + say.sharpestTag else ""); selected = picked; onClick { click(); true }
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(if (picked) 10.dp else 3.dp)).background(t.surface)) {
            ShotImage(hub, shot, sharp, Modifier.fillMaxSize())
            if (saved && !picking) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .28f)))
            Row(Modifier.align(Alignment.BottomStart).padding(5.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                if (shot.kind == Kind.VIDEO) Tag { Icon(Icons.Play, null, Modifier.size(13.dp), tint = Color.White) }
                if (shot.kind == Kind.RAW) Tag { T("RAW", Type.small.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp)), Color.White) }
            }
            // La más nítida de la serie: con su nombre si cabe, y si no, solo con la marca.
            if (best > 0) Row(Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(7.dp)).background(t.accent).padding(horizontal = 6.dp, vertical = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                Icon(Icons.Focus, null, Modifier.size(14.dp), tint = t.onAccent)
                if (best > 1) T(say.sharpestTag, Type.num.copy(fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)), t.onAccent, lines = 1)
            }
            if (saved) Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).size(20.dp).clip(RoundedCornerShape(7.dp)).background(Color.White), Alignment.Center) { Icon(Icons.Check, null, Modifier.size(14.dp), tint = Color.Black) }
        }
        if (picking) Box(
            Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp).clip(RoundedCornerShape(8.dp)).background(if (picked) t.accent else Color.Black.copy(alpha = .3f))
                .border(1.6.dp, if (picked) t.accent else Color.White, RoundedCornerShape(8.dp)), Alignment.Center,
        ) { if (picked) Icon(Icons.Check, null, Modifier.size(16.dp), tint = t.onAccent) }
    }
}

@Composable
private fun Tag(content: @Composable () -> Unit) = Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = .55f)).padding(horizontal = 5.dp, vertical = 3.dp)) { content() }

/** Tirador lateral para cruzar miles de fotos de un gesto. */
@Composable
private fun Scrubber(grid: LazyGridState, count: Int, height: Int, go: (Int) -> Unit, label: (Int) -> String?) {
    val t = tones
    val density = LocalDensity.current
    val knob = with(density) { 52.dp.toPx() }
    val travel = (height - knob - with(density) { 200.dp.toPx() }).coerceAtLeast(1f)
    var held by remember { mutableStateOf(false) }
    var y by remember { mutableFloatStateOf(0f) }
    val at by remember(count) { derivedStateOf { grid.firstVisibleItemIndex / (count - grid.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1).toFloat() } }
    val top = if (held) y else at.coerceIn(0f, 1f) * travel
    val shown by animateFloatAsState(if (held || grid.isScrollInProgress) 1f else 0f, tween(if (held || grid.isScrollInProgress) 120 else 900, if (held || grid.isScrollInProgress) 0 else 700), label = "scrub")
    val travelNow by rememberUpdatedState(travel)
    val countNow by rememberUpdatedState(count)
    val topNow by rememberUpdatedState(top)
    if (shown > .01f) Box(Modifier.fillMaxSize()) {
        Row(Modifier.align(Alignment.TopEnd).offset { IntOffset(0, top.roundToInt()) }.graphicsLayer { alpha = shown }, verticalAlignment = Alignment.CenterVertically) {
            if (held) label((y / travel * (count - 1)).toInt())?.let {
                Box(Modifier.padding(end = 10.dp).clip(RoundedCornerShape(14.dp)).background(t.ink).padding(horizontal = 14.dp, vertical = 10.dp)) { T(it, Type.num, t.bg) }
            }
            Box(Modifier.width(30.dp).height(52.dp).pointerInput(Unit) {
                detectVerticalDragGestures({ y = topNow; held = true }, { held = false }, { held = false }) { c, dy ->
                    c.consume()
                    y = (y + dy).coerceIn(0f, travelNow)
                    go((y / travelNow * (countNow - 1)).toInt())
                }
            }, Alignment.CenterEnd) { Box(Modifier.padding(end = 4.dp).width(6.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(if (held) t.accent else t.soft)) }
        }
    }
}

@Composable
private fun FolderGrid(hub: Hub, dirs: List<Folder>, sharp: Boolean, saved: Map<String, String>, icon: (String) -> ImageVector?, edit: (String) -> (() -> Unit)?, open: (String) -> Unit) {
    val t = tones
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 190.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        items(dirs, { it.id }) { d ->
            val fresh = remember(d, saved) { d.shots.count { it.key !in saved } }
            Column(Modifier.animateItem().press({ open(d.id) })) {
                // Tres copias apiladas, la primera arriba.
                Box(Modifier.fillMaxWidth().aspectRatio(1.08f), Alignment.Center) {
                    // En una serie, la más nítida va encima.
                    Pile(if (d.best.isEmpty()) d.shots else d.shots.sortedByDescending { it.key in d.best }) { s, m -> ShotImage(hub, s, sharp, m) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    icon(d.id)?.let { Icon(it, null, Modifier.padding(start = 6.dp, top = 8.dp, end = 6.dp).size(26.dp), tint = t.soft) }
                    Column(Modifier.weight(1f).padding(start = 6.dp, top = 8.dp)) {
                        T(d.title, Type.label, lines = 2)
                        T(if (fresh == 0) say.allSaved(say.files(d.shots.size)) else if (fresh == d.shots.size) say.files(fresh) else say.someNew(fresh, d.shots.size), Type.small, t.soft)
                    }
                    edit(d.id)?.let { IconBtn(Icons.Pencil, say.renameAlbum + ", " + d.title, it, tint = t.soft) }
                }
            }
        }
    }
}
