package app.alphareimagined.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import app.alphareimagined.core.say
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.ASIDE
import app.alphareimagined.Hub
import app.alphareimagined.core.Kind
import app.alphareimagined.core.Meta
import app.alphareimagined.core.Shot
import app.alphareimagined.core.dayTitle
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
fun ViewerScreen(hub: Hub, st: GalleryState, start: Int, back: () -> Unit, download: (Shot) -> Unit, show: (String) -> Unit, grade: (String) -> Unit, similar: (Shot) -> Unit) {
    val shots = remember { st.visible }
    val metas by hub.metas.collectAsStateWithLifecycle()
    val saved by hub.saved.collectAsStateWithLifecycle()
    val glances by hub.curator.glances.collectAsStateWithLifecycle()
    val settings by hub.prefs.flow.collectAsStateWithLifecycle()
    val pager = rememberPagerState(start.coerceIn(0, (shots.size - 1).coerceAtLeast(0))) { shots.size }
    var chrome by remember { mutableStateOf(true) }
    var naming by remember { mutableStateOf<Shot?>(null) }
    naming?.let { s -> AlphaTheme(true) { Sheet({ naming = null }) { SubjectChoice(glances[s.key]?.subject) { hub.curator.teach(s.key, it); naming = null } } } }
    var zoomed by remember { mutableStateOf(false) }
    BackHandler { back() }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, key = { shots[it].key }, userScrollEnabled = !zoomed, pageSpacing = 18.dp) { i ->
                Page(hub, shots[i], i == pager.settledPage, { chrome = !chrome }) { zoomed = it }
            }
            val shot = shots.getOrNull(pager.currentPage) ?: return@Box
            AnimatedVisibility(chrome, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                TopBar(null, back, Modifier.background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .7f), Color.Transparent))).statusBarsPadding()) {
                    T(say.of(pager.currentPage + 1, shots.size), Type.num, modifier = Modifier.padding(end = 8.dp))
                    if (settings.recognize && shot.key in glances) IconBtn(Icons.Similar, say.findSimilar, { similar(shot) })
                    else Spacer(Modifier.size(8.dp))
                }
            }
            AnimatedVisibility(chrome, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .86f)))).navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 44.dp, bottom = 14.dp)) {
                    Info(shot, metas[shot.key])
                    if (settings.recognize) glances[shot.key]?.let { g ->
                        Row(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .14f)).press({ naming = shot }).padding(horizontal = 12.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                            Icon(g.subject?.let(::iconOf) ?: Icons.Subjects, null, Modifier.size(18.dp)); T(g.subject?.let(say::title) ?: say.noSubject, Type.chip); Icon(Icons.Pencil, say.wrongSubject, Modifier.size(15.dp), tint = Color.White.copy(alpha = .7f))
                        }
                    }
                    val uri = saved[shot.key]
                    // Un vídeo en log que ya está en el móvil se puede llevar directo a la mesa de color.
                    if (uri != null && metas[shot.key]?.gamma?.log == true) Row(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .14f)).press({ grade(uri) }).padding(horizontal = 12.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Icon(Icons.Lut, null, Modifier.size(18.dp)); T(say.tryLuts, Type.chip)
                    }
                    Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp)) {
                        val on = shot.key in st.picked
                        Quiet(if (on) say.selected else say.selectOne, { st.picked = if (on) st.picked - shot.key else st.picked + shot.key }, Modifier.weight(1f), if (on) Icons.Check else null)
                        if (uri != null) Quiet(if (uri.startsWith(ASIDE)) say.viewAside else say.viewInGallery, { show(uri) }, Modifier.weight(1f)) else Primary(say.download, { download(shot) }, Modifier.weight(1f), Icons.Download)
                    }
                }
            }
        }
    }
}

private val hour = DateTimeFormatter.ofPattern("HH:mm")

/** Los datos en el orden en que los enseña la cámara: velocidad, diafragma, ISO, focal. */
@Composable
private fun Info(s: Shot, m: Meta?) {
    val soft = Color.White.copy(alpha = .72f)
    T(s.name, Type.head)
    T(listOfNotNull(dayTitle(s.day) + ", " + hour.format(Instant.ofEpochMilli(s.takenAt).atZone(ZoneId.systemDefault())), s.size.takeIf { it > 0 }?.let(::sizeText), m?.place).joinToString("  "), Type.small, soft, Modifier.padding(top = 3.dp))
    if (s.reduced) T(say.reducedNote, Type.small, soft)
    val data = listOfNotNull(m?.exposureText?.let { Icons.Shutter to it }, m?.aperture?.let { Icons.Aperture to "F" + Meta.trim(it) }, m?.iso?.let { Icons.Iso to "ISO $it" }, m?.focal?.let { Icons.Focal to Meta.trim(it) + " mm" })
    m?.gamma?.takeIf { it.log }?.let { Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Curve, null, Modifier.size(19.dp), tint = soft); T(it.title, Type.num.copy(fontSize = Type.label.fontSize), modifier = Modifier.padding(start = 6.dp)); T(it.gamut, Type.small, soft, Modifier.padding(start = 10.dp)) } }
    if (data.isNotEmpty()) {
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(18.dp)) {
            for ((icon, d) in data) Row(verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, Modifier.size(19.dp), tint = soft); T(d, Type.num.copy(fontSize = Type.label.fontSize), modifier = Modifier.padding(start = 6.dp)) }
        }
        m?.lens?.let { Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Lens, null, Modifier.size(19.dp), tint = soft); T(it, Type.small, soft, Modifier.padding(start = 6.dp)) } }
    }
}

@Composable
private fun Page(hub: Hub, shot: Shot, active: Boolean, tap: () -> Unit, onZoom: (Boolean) -> Unit) {
    var large by remember { mutableStateOf<Bitmap?>(null) }
    var small by remember { mutableStateOf(hub.images.peekMemory(shot)) }
    var progress by remember { mutableFloatStateOf(0f) }
    var why by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(active) {
        try {
            if (small == null) small = hub.images.thumb(shot)
            if (!active || large != null) return@LaunchedEffect
            if (shot.kind == Kind.VIDEO) { if (shot.key !in hub.saved.value) why = say.videoNote; return@LaunchedEffect }
            // Pasando rápido no pedimos nada: solo al quedarse en una foto.
            delay(if (hub.source?.canPeek == true) 90 else 450)
            large = hub.images.large(shot) { progress = it }
            if (large == null) why = say.noPreview
        } catch (_: IOException) {
            why = say.previewFailed
        }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(active) { if (!active) { scale = 1f; pan = Offset.Zero } }
    LaunchedEffect(scale > 1.02f, active) { if (active) onZoom(scale > 1.02f) }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { p ->
                if (scale > 1.02f) { scale = 1f; pan = Offset.Zero } else { scale = 3f; pan = (Offset(size.width / 2f, size.height / 2f) - p) * 2f }
            }) { tap() } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        val fingers = e.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1.02f) {
                            val next = (scale * e.calculateZoom()).coerceIn(1f, 8f)
                            val c = e.calculateCentroid(false).let { if (it == Offset.Unspecified) Offset.Zero else it - Offset(size.width / 2f, size.height / 2f) }
                            val f = next / scale
                            val limX = size.width * (next - 1) / 2; val limY = size.height * (next - 1) / 2
                            val q = (pan - c) * f + c + e.calculatePan()
                            pan = Offset(q.x.coerceIn(-limX, limX), q.y.coerceIn(-limY, limY)); scale = next
                            e.changes.forEach { it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }, Alignment.Center,
    ) {
        val layer = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y }
        small?.let { Image(remember(it) { it.asImageBitmap() }, null, layer, contentScale = ContentScale.Fit) }
        val seen by animateFloatAsState(if (large != null) 1f else 0f, label = "large")
        large?.let { Image(remember(it) { it.asImageBitmap() }, shot.name, layer.graphicsLayer { alpha = seen }, contentScale = ContentScale.Fit) }
        if (large == null && active) why?.let { T(it, Type.chip, Color.White, Modifier.background(Color.Black.copy(alpha = .6f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) }
        if (large == null && why == null && progress > 0f) Box(Modifier.align(Alignment.TopStart).fillMaxWidth(progress).height(3.dp).background(tones.accent))
    }
}
