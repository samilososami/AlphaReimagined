package app.alphareimagined.ui

import android.app.usage.StorageStatsManager
import android.os.Process
import android.os.storage.StorageManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.core.say
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Una parte de lo que ocupa la app. [act] es lo que se puede hacer con ella, si se puede hacer algo; [ask], si antes hay que preguntar. */
class Share(val name: String, val note: String, val size: Long, val icon: ImageVector, val act: String? = null, val ask: Boolean = false, val go: () -> Unit = {})

@Composable
fun StorageScreen(hub: Hub, back: () -> Unit, open: (Screen) -> Unit) {
    var round by remember { mutableIntStateOf(0) }
    val here by hub.looks.here.collectAsStateWithLifecycle()
    val mine by hub.looks.mine.collectAsStateWithLifecycle()
    val aside by hub.attic.items.collectAsStateWithLifecycle()
    val app = hub.app
    val sizes by produceState<LongArray?>(null, round, here, mine, aside, say) {
        value = withContext(Dispatchers.IO) {
            val eye = listOf("vision/eye.onnx", "vision/cut.onnx").sumOf { m -> runCatching { app.assets.openFd(m).use { it.length } }.getOrDefault(0L) }
            // Lo que cuenta el propio Android; si no contesta, lo que se vea desde dentro.
            val s = runCatching { app.getSystemService(StorageStatsManager::class.java).queryStatsForPackage(StorageManager.UUID_DEFAULT, app.packageName, Process.myUserHandle()) }.getOrNull()
            val body = s?.appBytes ?: java.io.File(app.applicationInfo.sourceDir).length()
            val luts = hub.looks.size; val zip = hub.attic.length; val prev = hub.images.diskSize(); val light = hub.lab.lightSize
            val inside = s?.dataBytes ?: app.dataDir.walk().filter { it.isFile }.sumOf { it.length() }
            longArrayOf((body - eye).coerceAtLeast(0), minOf(eye, body), luts, zip, prev, light, (inside - luts - zip - prev - light).coerceAtLeast(0), app.filesDir.usableSpace)
        }
    }
    BackHandler { back() }
    fun wipe(f: () -> Unit): () -> Unit = { hub.scope.launch { withContext(Dispatchers.IO) { f() }; round++ } }
    StorageView(sizes?.let { s ->
        listOf(
            Share(say.kindApp, say.kindAppNote, s[0], Icons.Phone), Share(say.kindEye, say.kindEyeNote, s[1], Icons.Subjects),
            Share(say.luts, say.lutsHave(hub.looks.packs.filter { it.id in here }.sumOf { it.looks.size } + mine.size, hub.looks.packs.sumOf { it.looks.size } + mine.size), s[2], Icons.Film, say.manage) { open(Screen.Looks) },
            Share(say.kindAside, if (aside.isEmpty()) say.empty else say.files(aside.size), s[3], Icons.Zip, if (aside.isEmpty()) null else say.manage) { open(Screen.Aside) },
            Share(say.kindPreviews, say.kindPreviewsNote, s[4], Icons.Image, if (s[4] == 0L) null else say.clear, go = wipe { hub.images.clear() }),
            Share(say.kindLight, say.kindLightNote, s[5], Icons.Resize, if (s[5] == 0L || hub.lab.busy) null else say.clear, go = wipe { hub.lab.drop() }),
            Share(say.kindData, say.kindDataNote, s[6], Icons.Clock),
        )
    }, sizes?.last() ?: 0L, back)
}

@Composable
fun StorageView(l: List<Share>?, free: Long, back: () -> Unit) {
    val t = tones
    var near by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding()) {
        TopBar(say.storage, back)
        if (l != null) Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 30.dp)) {
            Column(Modifier.padding(horizontal = 8.dp).padding(top = 8.dp)) {
                T(sizeText(near?.let { l[it].size } ?: l.sumOf { it.size }), Type.huge, lines = 1)
                T(near?.let { l[it].name } ?: say.storageTotal, Type.head, t.soft, Modifier.padding(top = 2.dp))
            }
            MemoryCard(l, near) { near = if (near == it) null else it }
            Column(Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(t.surface).padding(vertical = 4.dp)) {
                for ((i, s) in l.withIndex()) if (s.size > 0 || i < 4) Row(Modifier.fillMaxWidth().clickable { near = if (near == i) null else i }.background(if (near == i) t.raised else Color.Transparent).heightIn(min = 64.dp).padding(start = 18.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    // El mismo gris que lleva en la tarjeta.
                    Box(Modifier.padding(end = 14.dp).size(10.dp, 26.dp).clip(RoundedCornerShape(3.dp)).background(if (near == i) t.accent else shade(t, i, l.size)))
                    Column(Modifier.weight(1f).padding(vertical = 11.dp)) { T(s.name, Type.label); T(s.note, Type.small, t.soft, Modifier.padding(top = 1.dp)) }
                    Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
                        T(if (s.size == 0L) "0" else sizeText(s.size), Type.num)
                        if (s.act != null) Box(Modifier.clip(RoundedCornerShape(9.dp)).clickable(onClick = s.go).padding(horizontal = 6.dp, vertical = 6.dp)) { T(s.act, Type.chip, t.accentInk) }
                    }
                }
            }
            Row(Modifier.padding(horizontal = 8.dp).padding(top = 18.dp).fillMaxWidth(), Arrangement.SpaceBetween) { T(say.storagePhone, Type.small, t.soft); T(sizeText(free), Type.num, t.soft) }
        }
    }
}

private fun shade(t: Tones, i: Int, n: Int): Color = lerp(t.ink, t.line, .08f + .86f * i / (n - 1).coerceAtLeast(1))

/** Lo que ocupa cada cosa, repartido dentro de una tarjeta de memoria. Al tocar una parte, se enciende. */
@Composable
private fun MemoryCard(l: List<Share>, near: Int?, tap: (Int) -> Unit) {
    val t = tones
    // Lo que casi no ocupa se ve igual como una rayita: si no, parecería que no está.
    val parts = remember(l) { val all = l.sumOf { it.size }.coerceAtLeast(1).toFloat(); val raw = l.map { if (it.size == 0L) 0f else maxOf(it.size / all, .012f) }; val sum = raw.sum().coerceAtLeast(.001f); raw.map { it / sum } }
    Canvas(Modifier.padding(top = 20.dp).fillMaxWidth().aspectRatio(2.35f).semantics { contentDescription = l.joinToString { it.name + " " + sizeText(it.size) } }.pointerInput(parts) {
        detectTapGestures { p -> var x = 0f; val at = p.x / size.width; for ((i, k) in parts.withIndex()) { x += k; if (at <= x) { tap(i); break } } }
    }) {
        val r = 14.dp.toPx(); val cut = 26.dp.toPx(); val w = size.width; val h = size.height
        // Tumbada, con la esquina cortada arriba a la derecha y los contactos en ese lado.
        val body = Path().apply {
            moveTo(r, 0f); lineTo(w - cut, 0f); lineTo(w, cut); lineTo(w, h - r); quadraticTo(w, h, w - r, h); lineTo(r, h); quadraticTo(0f, h, 0f, h - r); lineTo(0f, r); quadraticTo(0f, 0f, r, 0f); close()
        }
        clipPath(body) {
            drawRect(t.raised)
            var x = 0f; val gap = 2.dp.toPx()
            for ((i, k) in parts.withIndex()) {
                if (k <= 0f) continue
                val wide = k * w
                drawRect(if (near == i) t.accent else shade(t, i, l.size).let { if (near != null) it.copy(alpha = .45f) else it }, Offset(x, 0f), Size((wide - gap).coerceAtLeast(1f), h)); x += wide
            }
        }
        val n = 7; val top = cut + 10.dp.toPx(); val room = h - top - 14.dp.toPx(); val step = room / n
        for (k in 0 until n) drawRoundRect(Color(0xFFD9B45F), Offset(w - 30.dp.toPx(), top + k * step), Size(20.dp.toPx(), step * .56f), CornerRadius(2.dp.toPx()))
    }
}
