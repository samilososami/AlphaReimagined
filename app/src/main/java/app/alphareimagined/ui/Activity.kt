package app.alphareimagined.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Shot
import app.alphareimagined.core.Tally
import app.alphareimagined.core.dayTitle
import app.alphareimagined.core.level
import app.alphareimagined.core.monthName
import app.alphareimagined.core.monthTitle
import app.alphareimagined.core.say
import app.alphareimagined.core.shortDay
import app.alphareimagined.core.streakDays
import app.alphareimagined.core.sum
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.cos
import kotlin.math.sin

/** Cuándo disparas: por días, por meses, por rachas y por horas. Se cuenta con tus propias fotos. */
@Composable
fun Activity(shots: List<Shot>, per: Map<LocalDate, Tally>, photo: @Composable (Shot, Modifier) -> Unit, show: (Set<LocalDate>) -> Unit, byMonth: Boolean = false) {
    if (per.isEmpty()) return
    val t = tones
    val byDay = remember(shots) { shots.groupBy { it.day } }
    val months = remember(per) { per.entries.groupBy({ YearMonth.from(it.key) }, { it.value }).mapValues { it.value.sum() } }
    val peak = remember(per) { per.maxBy { it.value.total }.key }
    val peakMonth = remember(months) { months.maxBy { it.value.total }.key }
    fun of(m: YearMonth) = per.keys.filterTo(HashSet()) { YearMonth.from(it) == m }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 130.dp), Arrangement.spacedBy(30.dp)) {
        Heat(per, months, peak, peakMonth, byMonth, show, ::of)

        // Lo más activo, en copias apiladas como las carpetas: se reconoce por las fotos, no por la fecha.
        Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp)) {
            Best(say.statPeak, dayTitle(peak), per.getValue(peak).total, byDay[peak].orEmpty(), photo, Modifier.weight(1f)) { show(setOf(peak)) }
            Best(say.statMonth, monthTitle(peakMonth), months.getValue(peakMonth).total, remember(byDay, peakMonth) { of(peakMonth).sortedByDescending { per.getValue(it).total }.mapNotNull { byDay[it]?.lastOrNull() }.let { l -> if (l.size > 3) l - l.first() else l } }, photo, Modifier.weight(1f)) { show(of(peakMonth)) }
        }

        val run = remember(per) { streakDays(per.keys) }
        if (run.size > 1) Column {
            Title(Icons.Film, say.streak(run.size), say.range(shortDay(run.first(), year = false), shortDay(run.last(), year = false)))
            Strip(run, byDay, photo) { show(setOf(it)) }
        }
        Hours(shots)
    }
}

@Composable
private fun Title(icon: ImageVector, title: String, note: String? = null) = Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(24.dp), tint = tones.accentInk)
    T(title, Type.head, modifier = Modifier.weight(1f), lines = 1)
    if (note != null) T(note, Type.small, tones.soft)
}

// Mapa de calor

/** Del fondo de la tarjeta al naranja de la app, en cinco pasos. */
private fun heat(level: Int, t: Tones): Color = if (level == 0) t.ink.copy(alpha = .06f) else lerp(t.surface, t.accent, floatArrayOf(0f, .22f, .42f, .62f, .82f, 1f)[level])

@Composable
private fun Heat(per: Map<LocalDate, Tally>, months: Map<YearMonth, Tally>, peak: LocalDate, peakMonth: YearMonth, start: Boolean, show: (Set<LocalDate>) -> Unit, of: (YearMonth) -> Set<LocalDate>) {
    val t = tones
    var byMonth by remember { mutableStateOf(start) }
    var day by remember(per) { mutableStateOf(peak) }
    var month by remember(per) { mutableStateOf(peakMonth) }
    Column(Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(t.surface).padding(top = 14.dp, bottom = 12.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Chip(say.viewDays, !byMonth, { byMonth = false }); Chip(say.viewMonths, byMonth, { byMonth = true })
            Spacer(Modifier.weight(1f))
            if (!byMonth) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                T(say.less, Type.small, t.soft, Modifier.padding(end = 3.dp))
                for (k in 1..5) Box(Modifier.size(13.dp).clip(RoundedCornerShape(4.dp)).background(heat(k, t)))
                T(say.more, Type.small, t.soft, Modifier.padding(start = 3.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        AnimatedContent(byMonth, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "heat") { m ->
            if (m) MonthBars(months, month) { month = it } else DayHeat(per, per.getValue(peak).total, day) { day = it }
        }
        // El detalle tiene sitio fijo: al tocar otra casilla no baila nada.
        val n = if (byMonth) months[month] else per[day]
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 10.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(if (byMonth) monthTitle(month) else dayTitle(day), Type.label, lines = 1)
                T(say.files(n?.total ?: 0), Type.small, t.soft, lines = 1)
            }
            if (n != null) Chip(say.viewPhotos, false, { show(if (byMonth) of(month) else setOf(day)) }, icon = Icons.Image)
        }
    }
}

private val CellSize = 21.dp
private val Pitch = 25.dp

/** Semanas en columnas y días en filas, hasta hoy, con los meses arriba. */
@Composable
private fun DayHeat(per: Map<LocalDate, Tally>, most: Int, picked: LocalDate, pick: (LocalDate) -> Unit) {
    val t = tones; val tm = rememberTextMeasurer()
    val top = 22.dp
    val end = remember(per) { maxOf(per.keys.max(), LocalDate.now()) }
    // Como poco, lo que cabe a lo ancho, para que con pocos días no quede una tira a medias.
    val start = remember(per) { minOf(per.keys.min(), end.minusWeeks(15)).let { it.minusDays(it.dayOfWeek.value - 1L) } }
    val weeks = ChronoUnit.WEEKS.between(start, end).toInt() + 1
    val small = Type.small.copy(fontSize = 12.sp, lineHeight = 14.sp, color = t.soft)
    Row(Modifier.fillMaxWidth().padding(start = 16.dp)) {
        Column(Modifier.padding(top = top).width(20.dp)) { for (d in say.weekdays) Box(Modifier.height(Pitch), Alignment.CenterStart) { T(d, small, t.soft) } }
        Box(Modifier.weight(1f).horizontalScroll(rememberScrollState(Int.MAX_VALUE))) {
            Canvas(Modifier.size(Pitch * weeks + 12.dp, Pitch * 7 + top).semantics { contentDescription = dayTitle(picked) }.pointerInput(per) {
                detectTapGestures { p ->
                    val w = (p.x / Pitch.toPx()).toInt(); val d = ((p.y - top.toPx()) / Pitch.toPx()).toInt()
                    if (w in 0 until weeks && d in 0..6) start.plusDays(w * 7L + d).takeIf { !it.isAfter(end) }?.let(pick)
                }
            }) {
                val s = Pitch.toPx(); val c = CellSize.toPx(); val gap = (s - c) / 2; val r = CornerRadius(6.5.dp.toPx())
                for (w in 0 until weeks) for (d in 0..6) {
                    val day = start.plusDays(w * 7L + d)
                    if (day.isAfter(end)) break
                    if (day.dayOfMonth == 1 && w < weeks - 1 || w == 0 && d == 0 && day.dayOfMonth < 15) {
                        val m = YearMonth.from(day)
                        drawText(tm, monthName(m) + if (m.monthValue == 1) " ${m.year}" else "", Offset(w * s + gap, 0f), small, softWrap = false, maxLines = 1, size = Size(s * 4, top.toPx()))
                    }
                    val at = Offset(w * s + gap, top.toPx() + d * s + gap)
                    drawRoundRect(heat(level(per[day]?.total ?: 0, most), t), at, Size(c, c), r)
                    if (day == picked) drawRoundRect(t.ink, at - Offset(gap, gap) + Offset(1f, 1f), Size(s - 2f, s - 2f), CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx()))
                }
            }
        }
    }
}

/** Los doce meses de un año, en columnas. El elegido, en naranja. */
@Composable
private fun MonthBars(months: Map<YearMonth, Tally>, picked: YearMonth, pick: (YearMonth) -> Unit) {
    val t = tones
    val years = remember(months) { months.keys.map { it.year }.distinct().sorted() }
    var year by remember(months) { mutableIntStateOf(picked.year) }
    val most = remember(months) { months.values.maxOf { it.total } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(36.dp), Arrangement.Center, Alignment.CenterVertically) {
            val i = years.indexOf(year)
            Step(Icons.Back, i > 0) { year = years[i - 1] }
            T("$year", Type.head.copy(textAlign = TextAlign.Center), modifier = Modifier.width(92.dp))
            Step(Icons.Next, i < years.lastIndex) { year = years[i + 1] }
        }
        Row(Modifier.fillMaxWidth().height(161.dp), verticalAlignment = Alignment.Bottom) {
            for (k in 1..12) {
                val m = YearMonth.of(year, k); val n = months[m]?.total ?: 0; val on = m == picked
                Column(Modifier.weight(1f).height(161.dp).press({ pick(m) }).semantics { contentDescription = "${monthTitle(m)}, ${say.files(n)}" }, Arrangement.Bottom, Alignment.CenterHorizontally) {
                    if (on && n > 0) T(say.number(n), Type.num.copy(fontSize = 12.sp, lineHeight = 16.sp), softWrap = false)
                    Box(Modifier.width(18.dp).height((116.dp * (n / most.toFloat())).coerceAtLeast(5.dp)).clip(RoundedCornerShape(6.dp)).background(if (on) t.accent else if (n == 0) t.ink.copy(alpha = .06f) else t.ink.copy(alpha = .26f)))
                    T(monthName(m).take(1), Type.small.copy(fontSize = 12.sp), if (on) t.ink else t.soft, Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun Step(icon: ImageVector, on: Boolean, go: () -> Unit) = Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).press(go, on), Alignment.Center) {
    Icon(icon, null, Modifier.size(20.dp), tint = if (on) tones.ink else tones.line)
}

// Lo más activo

@Composable
private fun Best(label: String, title: String, count: Int, shots: List<Shot>, photo: @Composable (Shot, Modifier) -> Unit, modifier: Modifier, open: () -> Unit) {
    val t = tones
    Column(modifier.press(open)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.08f), Alignment.Center) { Pile(shots, photo) }
        Column(Modifier.padding(start = 6.dp, top = 8.dp)) {
            T(label, Type.small, t.soft)
            T(title, Type.label, lines = 2)
            T(say.files(count), Type.small, t.soft)
        }
    }
}

/** Tres copias apiladas, la primera arriba. */
@Composable
internal fun BoxScope.Pile(shots: List<Shot>, photo: @Composable (Shot, Modifier) -> Unit) {
    val t = tones
    shots.take(3).withIndex().reversed().forEach { (i, s) ->
        Box(Modifier.align(Alignment.Center).fillMaxSize(.84f).fan(i).background(t.raised).padding(5.dp).clip(RoundedCornerShape(8.dp)).background(t.surface)) { photo(s, Modifier.fillMaxSize()) }
    }
}

// La racha, en un carrete: un fotograma por día, con su fecha impresa en el borde como el número de la película

// Base de película: casi negra en claro y tostada en oscuro, para que se vean las perforaciones.
private fun base(t: Tones) = if (t.dark) Color(0xFF3B2F26) else Color(0xFF17130F)
private val Print = Color(0xFFFF9A5C)

@Composable
private fun Strip(days: List<LocalDate>, byDay: Map<LocalDate, List<Shot>>, photo: @Composable (Shot, Modifier) -> Unit, open: (LocalDate) -> Unit) {
    val hole = tones.bg; val film = base(tones)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        days.forEachIndexed { i, d ->
            Column(Modifier.width(98.dp).background(film).press({ open(d) }, depth = .985f).semantics { contentDescription = "${dayTitle(d)}, ${say.files(byDay[d]?.size ?: 0)}" }) {
                Perforation(hole)
                Box(Modifier.padding(horizontal = 4.dp).fillMaxWidth().height(62.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF2B2520))) {
                    byDay[d]?.let { l -> photo(l.firstOrNull { it.kind == Kind.JPEG } ?: l.first(), Modifier.fillMaxSize()) }
                }
                Row(Modifier.padding(horizontal = 6.dp).height(17.dp), verticalAlignment = Alignment.CenterVertically) {
                    val edge = Type.num.copy(fontSize = 11.sp, lineHeight = 13.sp)
                    T(shortDay(d, year = false).uppercase(), edge, Print, Modifier.weight(1f), lines = 1); T("${byDay[d]?.size ?: 0}", edge, Print.copy(alpha = .7f))
                }
                Perforation(hole)
            }
        }
    }
}

@Composable
private fun Perforation(hole: Color) = Canvas(Modifier.fillMaxWidth().height(13.dp)) {
    val n = 7; val s = size.width / n; val w = 6.5.dp.toPx(); val h = 5.dp.toPx()
    for (i in 0 until n) drawRoundRect(hole, Offset((i + .5f) * s - w / 2, (size.height - h) / 2), Size(w, h), CornerRadius(1.6.dp.toPx()))
}

// Las horas, en un dial de 24 con el mediodía arriba

private enum class Part(val icon: ImageVector, val hours: List<Int>) {
    MORNING(Icons.Dawn, (6..11).toList()), AFTERNOON(Icons.Sun, (12..17).toList()), EVENING(Icons.Dusk, (18..21).toList()), NIGHT(Icons.Moon, listOf(22, 23, 0, 1, 2, 3, 4, 5));
    val title get() = when (this) { MORNING -> say.morning; AFTERNOON -> say.afternoon; EVENING -> say.evening; NIGHT -> say.night }
}

@Composable
private fun Hours(shots: List<Shot>) {
    val t = tones
    val by = remember(shots) { IntArray(24).also { a -> for (s in shots) if (s.takenAt > 0) a[Instant.ofEpochMilli(s.takenAt).atZone(ZoneId.systemDefault()).hour]++ } }
    val all = by.sum()
    if (all == 0) return
    val best = by.indices.maxBy { by[it] }
    Column {
        Title(Icons.Clock, say.timeOfDay)
        Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
            Box(Modifier.size(172.dp), Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r0 = size.width * .25f; val reach = size.width * .225f; val w = 7.dp.toPx()
                    for (h in 0..23) {
                        val a = Math.toRadians((h - 12) * 15.0 - 90).toFloat()
                        val dir = Offset(cos(a), sin(a)); val from = center + dir * r0
                        drawLine(t.ink.copy(alpha = .08f), from, center + dir * (r0 + reach), w, StrokeCap.Round)
                        if (by[h] > 0) drawLine(if (h == best) t.accent else t.ink.copy(alpha = .5f), from, center + dir * (r0 + reach * by[h] / by[best]), w, StrokeCap.Round)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) { T("%02d:00".format(best), Type.head); T(say.peakHour, Type.small.copy(fontSize = 12.sp, lineHeight = 14.sp), t.soft) }
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) {
                val top = Part.entries.maxBy { p -> p.hours.sumOf { by[it] } }
                for (p in Part.entries) Row(verticalAlignment = Alignment.CenterVertically) {
                    val ink = if (p == top) t.ink else t.soft
                    Icon(p.icon, null, Modifier.size(22.dp), tint = if (p == top) t.accentInk else t.soft)
                    T(p.title, if (p == top) Type.label else Type.body, ink, Modifier.weight(1f).padding(start = 10.dp), lines = 1)
                    T("${Math.round(100f * p.hours.sumOf { by[it] } / all)} %", Type.num, ink)
                }
            }
        }
    }
}
