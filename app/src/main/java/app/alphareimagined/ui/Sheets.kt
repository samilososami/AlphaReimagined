package app.alphareimagined.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.alphareimagined.Count
import app.alphareimagined.core.Group
import app.alphareimagined.core.IsoBand
import app.alphareimagined.core.Meta
import app.alphareimagined.core.Query
import app.alphareimagined.core.Shape
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Sort
import app.alphareimagined.core.monthTitle
import java.time.LocalDate
import java.time.YearMonth

enum class Sheet { GROUP, FILTER, DATES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GallerySheet(sheet: Sheet, st: GalleryState, shots: List<Shot>, metas: Map<String, Meta>, indexing: Count?, peek: Boolean, close: () -> Unit) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = tones.surface, contentColor = tones.ink,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)) {
        when (sheet) {
            Sheet.GROUP -> GroupSheet(st.query.group) { st.query = st.query.copy(group = it); st.folder = null; close() }
            Sheet.FILTER -> FilterSheet(st.query, shots, metas, indexing, peek) { st.query = it }
            Sheet.DATES -> DateSheet(st.query, shots, { a, b -> st.query = st.query.copy(from = a, to = b) }, close)
        }
    }
}

@Composable
fun GroupSheet(value: Group, pick: (Group) -> Unit) {
    val t = tones
    Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
        T("Ver en carpetas", Type.title, modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 10.dp))
        for (g in Group.entries) Row(Modifier.fillMaxWidth().clickable { pick(g) }.heightIn(min = 54.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            T(g.title, Type.label, if (g == value) t.accentInk else t.ink, Modifier.weight(1f))
            if (g == value) Icon(Icons.Check, null, tint = t.accentInk)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Block(title: String, content: @Composable () -> Unit) = Column(Modifier.padding(top = 20.dp)) {
    T(title, Type.label, modifier = Modifier.padding(bottom = 10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

private fun <E> Set<E>.flip(e: E) = if (e in this) this - e else this + e

@Composable
fun FilterSheet(q: Query, shots: List<Shot>, metas: Map<String, Meta>, indexing: Count?, peek: Boolean, set: (Query) -> Unit) {
    val t = tones
    val mine = remember(shots, metas) { shots.mapNotNull { metas[it.key] } }
    val lenses = remember(mine) { mine.mapNotNull { it.lens }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value } }
    val places = remember(mine) { mine.mapNotNull { it.place }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value } }
    val iso = remember(mine) { IsoBand.entries.filter { b -> mine.any { it.iso != null && it.iso in b.range } } }
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Ordenar y filtrar", Type.title, modifier = Modifier.weight(1f))
        }
        Block("Ordenar por") {
            for (s in Sort.entries) if (s.ordinal < 3 || mine.any { it.lens != null || it.iso != null }) Chip(s.title, q.sort == s, { set(q.copy(sort = s)) })
        }
        Segments(listOf(Triple(false, if (q.sort == Sort.DATE) "Nuevas primero" else "Descendente", null), Triple(true, if (q.sort == Sort.DATE) "Antiguas primero" else "Ascendente", null)),
            q.ascending, { set(q.copy(ascending = it)) }, Modifier.padding(top = 12.dp))
        Block("Orientación") { for (s in Shape.entries) Chip(s.title, q.shape == s, { set(q.copy(shape = if (q.shape == s) null else s)) }) }
        if (lenses.isNotEmpty()) Block("Objetivo") { for ((l, n) in lenses) Chip("$l  $n", l in q.lenses, { set(q.copy(lenses = q.lenses.flip(l))) }) }
        if (iso.isNotEmpty()) Block("ISO") { for (b in iso) Chip(b.title, b in q.iso, { set(q.copy(iso = q.iso.flip(b))) }) }
        if (places.isNotEmpty()) Block("Lugar") { for ((l, n) in places) Chip("$l  $n", l in q.places, { set(q.copy(places = q.places.flip(l))) }) }
        val note = when {
            indexing != null -> "Leyendo los datos de cada foto: ${indexing.done} de ${indexing.total}. Irán saliendo más filtros."
            !peek && lenses.isEmpty() -> "Por Wi-Fi esta cámara no deja leer el objetivo ni la ISO sin bajar la foto entera. Conéctala una vez por cable y los recordaré."
            !peek -> "Objetivo, ISO y lugar salen de las fotos que ya he leído por cable o abierto a pantalla completa."
            places.isEmpty() -> "No hay fotos con ubicación. La cámara solo la guarda si la enlazas por Bluetooth con el móvil al disparar."
            else -> null
        }
        if (note != null) T(note, Type.small, t.soft, Modifier.padding(top = 20.dp))
        if (q.narrowed) Quiet("Quitar filtros", { set(Query(sort = q.sort, ascending = q.ascending, group = q.group)) }, Modifier.fillMaxWidth().padding(top = 20.dp))
    }
}

/** Calendario de disparos: cuanto más oscuro el día, más fotos hiciste. */
@Composable
fun DateSheet(q: Query, shots: List<Shot>, set: (LocalDate?, LocalDate?) -> Unit, close: () -> Unit) {
    val t = tones
    val per = remember(shots) { shots.groupingBy { it.day }.eachCount() }
    val months = remember(per) { per.keys.map { YearMonth.from(it) }.distinct().sortedDescending() }
    val most = remember(per) { (per.values.maxOrNull() ?: 1).toFloat() }
    fun tap(d: LocalDate) = when {
        q.from == null || q.from != q.to -> set(d, d)
        d == q.from -> set(null, null)
        d.isBefore(q.from) -> set(d, q.from)
        else -> set(q.from, d)
    }
    Column(Modifier.navigationBarsPadding()) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            T(if (q.from == null) "Elige los días" else rangeText(q), Type.title)
            T("Toca un día, o el primero y el último de un tramo.", Type.small, t.soft, Modifier.padding(top = 4.dp, bottom = 12.dp))
        }
        LazyColumn(Modifier.weight(1f, fill = false).padding(horizontal = 18.dp)) {
            items(months, { it.toString() }) { m ->
                Column(Modifier.padding(bottom = 18.dp)) {
                    T(monthTitle(m), Type.label, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
                    val lead = m.atDay(1).dayOfWeek.value - 1
                    for (w in 0 until (lead + m.lengthOfMonth() + 6) / 7) Row {
                        for (k in 0..6) {
                            val n = w * 7 + k - lead + 1
                            Box(Modifier.weight(1f).aspectRatio(1.12f).padding(2.dp), Alignment.Center) {
                                if (n in 1..m.lengthOfMonth()) {
                                    val d = m.atDay(n)
                                    val c = per[d] ?: 0
                                    val on = q.from != null && !d.isBefore(q.from) && !d.isAfter(q.to)
                                    val r = kotlin.math.sqrt(c / most)
                                    val heat = if (c == 0) 0f else if (r < .6f) .07f + .3f * r else .58f + .3f * (r - .6f)
                                    Box(
                                        Modifier.fillMaxWidth().aspectRatio(1.12f).clip(RoundedCornerShape(11.dp)).background(if (on) t.accent else t.ink.copy(alpha = heat))
                                            .then(if (c > 0) Modifier.clickable { tap(d) } else Modifier).semantics { contentDescription = "$n, ${files(c)}" }, Alignment.Center,
                                    ) { T("$n", Type.num.copy(textAlign = TextAlign.Center), if (on) t.onAccent else if (heat > .42f) t.bg else if (c > 0) t.ink else t.soft.copy(alpha = .6f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
            if (q.from != null) Quiet("Todos los días", { set(null, null); close() }, Modifier.weight(1f))
            Primary(if (q.from == null) "Cerrar" else "Ver ${files(per.filterKeys { !it.isBefore(q.from) && !it.isAfter(q.to) }.values.sum())}", close, Modifier.weight(1f))
        }
        Spacer(Modifier.size(4.dp))
    }
}
