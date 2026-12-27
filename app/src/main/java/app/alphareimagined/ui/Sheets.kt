package app.alphareimagined.ui

import androidx.compose.ui.graphics.vector.ImageVector
import app.alphareimagined.core.say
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
import app.alphareimagined.core.Glance
import app.alphareimagined.core.Group
import app.alphareimagined.core.IsoBand
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Meta
import app.alphareimagined.core.Query
import app.alphareimagined.core.Shape
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Sort
import app.alphareimagined.core.Subject
import app.alphareimagined.core.monthTitle
import java.time.LocalDate
import java.time.YearMonth

enum class Sheet { GROUP, FILTER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GallerySheet(sheet: Sheet, st: GalleryState, shots: List<Shot>, metas: Map<String, Meta>, indexing: Count?, peek: Boolean, glances: Map<String, Glance>?, close: () -> Unit) {
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = tones.surface, contentColor = tones.ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        when (sheet) {
            Sheet.GROUP -> GroupSheet(st.query.group, glances != null) { st.query = st.query.copy(group = it, like = null); st.folder = null; close() }
            Sheet.FILTER -> FilterSheet(st.query, shots, metas, indexing, peek, glances.orEmpty()) { st.query = it }
        }
    }
}

@Composable
fun GroupSheet(value: Group, smart: Boolean = true, pick: (Group) -> Unit) {
    val t = tones
    Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
        T(say.groupTitle, Type.title, modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 10.dp))
        for (g in Group.entries) if (smart || g !in SMART) Row(Modifier.fillMaxWidth().clickable { pick(g) }.heightIn(min = 54.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(iconOf(g), null, Modifier.padding(end = 16.dp).size(24.dp), tint = if (g == value) t.accentInk else t.soft)
            Column(Modifier.weight(1f)) {
                T(say.title(g), Type.label, if (g == value) t.accentInk else t.ink)
                if (g in SMART) T(say.groupHint, Type.small, t.soft)
            }
            if (g == value) Icon(Icons.Check, null, tint = t.accentInk)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Block(icon: ImageVector, title: String, content: @Composable () -> Unit) = Column(Modifier.padding(top = 22.dp)) {
    Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Icon(icon, null, Modifier.size(20.dp), tint = tones.soft); T(title, Type.label) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

private fun <E> Set<E>.flip(e: E) = if (e in this) this - e else this + e

@Composable
fun FilterSheet(q: Query, shots: List<Shot>, metas: Map<String, Meta>, indexing: Count?, peek: Boolean, glances: Map<String, Glance> = emptyMap(), set: (Query) -> Unit) {
    val t = tones
    val mine = remember(shots, metas) { shots.mapNotNull { metas[it.key] } }
    val lenses = remember(mine) { mine.mapNotNull { it.lens }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value } }
    val places = remember(mine) { mine.mapNotNull { it.place }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value } }
    val subjects = remember(shots, glances) { shots.mapNotNull { glances[it.key]?.subject }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value } }
    val logs = remember(mine) { mine.count { it.gamma?.log == true } }
    val iso = remember(mine) { IsoBand.entries.filter { b -> mine.any { it.iso != null && it.iso in b.range } } }
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(say.sortFilter, Type.title, modifier = Modifier.weight(1f))
        }
        Block(Icons.Sort, say.sortBy) {
            for (s in Sort.entries) if (s.ordinal < 3 || mine.any { it.lens != null || it.iso != null }) Chip(say.title(s), q.sort == s, { set(q.copy(sort = s)) })
        }
        Segments(listOf(Triple(false, if (q.sort == Sort.DATE) say.newest else say.descending, null), Triple(true, if (q.sort == Sort.DATE) say.oldest else say.ascending, null)),
            q.ascending, { set(q.copy(ascending = it)) }, Modifier.padding(top = 12.dp))
        if (subjects.isNotEmpty()) Block(Icons.Subjects, say.subject) { for ((s, n) in subjects) Chip("${say.title(s)}  $n", s in q.subjects, { set(q.copy(subjects = q.subjects.flip(s))) }, icon = iconOf(s)) }
        Block(Icons.Image, say.orientation) { for (s in Shape.entries) Chip(say.title(s), q.shape == s, { set(q.copy(shape = if (q.shape == s) null else s)) }, icon = if (s == Shape.WIDE) Icons.Wide else Icons.Tall) }
        if (logs > 0 || q.log) Block(Icons.Film, say.title(Kind.VIDEO)) { Chip("${say.logOnly}  $logs", q.log, { set(q.copy(log = !q.log, kinds = if (q.log) q.kinds else emptySet())) }, icon = Icons.Curve) }
        if (lenses.isNotEmpty()) Block(Icons.Lens, say.lens) { for ((l, n) in lenses) Chip("$l  $n", l in q.lenses, { set(q.copy(lenses = q.lenses.flip(l))) }) }
        if (iso.isNotEmpty()) Block(Icons.Iso, "ISO") { for (b in iso) Chip(say.title(b), b in q.iso, { set(q.copy(iso = q.iso.flip(b))) }) }
        if (places.isNotEmpty()) Block(Icons.Place, say.place) { for ((l, n) in places) Chip("$l  $n", l in q.places, { set(q.copy(places = q.places.flip(l))) }) }
        val note = when {
            indexing != null -> say.indexingNote(indexing.done, indexing.total)
            !peek && lenses.isEmpty() -> say.noPeekNote
            !peek -> say.somePeekNote
            places.isEmpty() -> say.noPlaceNote
            else -> null
        }
        if (note != null) T(note, Type.small, t.soft, Modifier.padding(top = 20.dp))
        if (q.narrowed) Quiet(say.clearFilters, { set(Query(sort = q.sort, ascending = q.ascending, group = q.group)) }, Modifier.fillMaxWidth().padding(top = 20.dp))
    }
}

/** Las que salen de mirar las fotos. */
internal val SMART = setOf(Group.SUBJECT, Group.ALIKE)

internal fun iconOf(s: Subject): ImageVector = when (s) {
    Subject.PORTRAIT -> Icons.Portrait; Subject.PEOPLE -> Icons.People; Subject.ACTION -> Icons.Action; Subject.LANDSCAPE -> Icons.Mountains; Subject.WATER -> Icons.Waves
    Subject.CITY -> Icons.City; Subject.INDOOR -> Icons.Sofa; Subject.NIGHT -> Icons.Moon; Subject.SUNSET -> Icons.Dusk; Subject.ANIMAL -> Icons.Paw; Subject.FOOD -> Icons.Food
    Subject.PLANT -> Icons.Leaf; Subject.VEHICLE -> Icons.Car; Subject.OBJECT -> Icons.Cube
}

internal fun iconOf(g: Group): ImageVector = when (g) {
    Group.SUBJECT -> Icons.Subjects; Group.ALIKE -> Icons.Alike
    Group.NONE -> Icons.Grid; Group.ALBUM -> Icons.Folder; Group.DAY -> Icons.Day; Group.MONTH -> Icons.Month
    Group.LENS -> Icons.Lens; Group.PLACE -> Icons.Place; Group.KIND -> Icons.Film
}
